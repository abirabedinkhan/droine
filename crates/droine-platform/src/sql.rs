//! SQLite for `android.database.sqlite`, over a compact binary protocol.
//!
//! Values: 0 null, 1 i64, 2 f64, 3 text, 4 blob; lengths are i32, everything little-endian.
//! Results start with 0 (success) or 1 (error: code, message).

use jni::objects::{JByteArray, JClass, JString};
use jni::sys::{jbyteArray, jint, jlong};
use jni::JNIEnv;
use rusqlite::types::{Value, ValueRef};
use rusqlite::{Connection, OpenFlags};
use std::collections::HashMap;
use std::sync::{Arc, Mutex, OnceLock};

type Db = Arc<Mutex<Connection>>;
#[derive(Default)]
struct Dbs {
    next: i64,
    map: HashMap<i64, Db>,
}
fn dbs() -> &'static Mutex<Dbs> {
    static D: OnceLock<Mutex<Dbs>> = OnceLock::new();
    D.get_or_init(Default::default)
}

fn put(o: &mut Vec<u8>, b: &[u8]) {
    o.extend((b.len() as i32).to_le_bytes());
    o.extend(b);
}
fn error(e: &rusqlite::Error) -> Vec<u8> {
    let code = e.sqlite_error().map_or(1, |e| e.extended_code);
    let mut o = vec![1];
    o.extend(code.to_le_bytes());
    put(&mut o, e.to_string().as_bytes());
    o
}
fn args(mut b: &[u8]) -> Option<Vec<Value>> {
    fn take<'a>(b: &mut &'a [u8], n: usize) -> Option<&'a [u8]> {
        let r = b.get(..n)?;
        *b = &b[n..];
        Some(r)
    }
    let mut v = vec![];
    while !b.is_empty() {
        let kind = take(&mut b, 1)?[0];
        v.push(match kind {
            0 => Value::Null,
            1 => Value::Integer(i64::from_le_bytes(take(&mut b, 8)?.try_into().ok()?)),
            2 => Value::Real(f64::from_le_bytes(take(&mut b, 8)?.try_into().ok()?)),
            k => {
                let n = i32::from_le_bytes(take(&mut b, 4)?.try_into().ok()?);
                let d = take(&mut b, usize::try_from(n).ok()?)?.to_vec();
                if k == 3 {
                    Value::Text(String::from_utf8_lossy(&d).into_owned())
                } else {
                    Value::Blob(d)
                }
            }
        });
    }
    Some(v)
}

/// Opens a database and registers Android's collations.
fn open(path: &str, flags: i32) -> Result<Connection, rusqlite::Error> {
    // OPEN_READONLY is 1, CREATE_IF_NECESSARY 0x10000000.
    let mut f = OpenFlags::SQLITE_OPEN_NO_MUTEX;
    if flags & 1 != 0 {
        f |= OpenFlags::SQLITE_OPEN_READ_ONLY;
    } else {
        f |= OpenFlags::SQLITE_OPEN_READ_WRITE;
        if flags & 0x1000_0000 != 0 {
            f |= OpenFlags::SQLITE_OPEN_CREATE;
        }
    }
    let c = if path == ":memory:" {
        Connection::open_in_memory()?
    } else {
        Connection::open_with_flags(path, f)?
    };
    c.busy_timeout(std::time::Duration::from_millis(2500))?;
    for n in ["LOCALIZED", "UNICODE"] {
        c.create_collation(n, |a, b| a.to_lowercase().cmp(&b.to_lowercase()))?;
    }
    if flags & 1 == 0 {
        c.execute_batch(
            "CREATE TABLE IF NOT EXISTS android_metadata (locale TEXT);
             INSERT INTO android_metadata SELECT 'en_US'
             WHERE NOT EXISTS (SELECT 1 FROM android_metadata);",
        )?;
    }
    Ok(c)
}

/// Mode 0 returns columns and rows, 1 executes, 2 only compiles (columns, parameters, read-only).
fn run(c: &Connection, sql: &str, a: &[Value], mode: i32) -> Result<Vec<u8>, rusqlite::Error> {
    let mut o = vec![0];
    let mut s = c.prepare_cached(sql)?;
    if mode == 2 {
        o.extend((s.parameter_count() as i32).to_le_bytes());
        o.push(s.readonly() as u8);
        return Ok(o);
    }
    let n = s.parameter_count().min(a.len());
    for (i, v) in a[..n].iter().enumerate() {
        s.raw_bind_parameter(i + 1, v)?;
    }
    if mode == 1 {
        // Statements such as PRAGMA may return rows, which are ignored.
        {
            let mut r = s.raw_query();
            while r.next()?.is_some() {}
        }
        o.extend((c.changes() as i64).to_le_bytes());
        o.extend(c.last_insert_rowid().to_le_bytes());
        return Ok(o);
    }
    let names: Vec<String> = s.column_names().iter().map(|s| s.to_string()).collect();
    o.extend((names.len() as i32).to_le_bytes());
    for n in &names {
        put(&mut o, n.as_bytes());
    }
    let mut r = s.raw_query();
    while let Some(row) = r.next()? {
        o.push(1);
        for i in 0..names.len() {
            match row.get_ref(i)? {
                ValueRef::Null => o.push(0),
                ValueRef::Integer(v) => {
                    o.push(1);
                    o.extend(v.to_le_bytes());
                }
                ValueRef::Real(v) => {
                    o.push(2);
                    o.extend(v.to_le_bytes());
                }
                ValueRef::Text(t) => {
                    o.push(3);
                    put(&mut o, t);
                }
                ValueRef::Blob(b) => {
                    o.push(4);
                    put(&mut o, b);
                }
            }
        }
    }
    o.push(0);
    Ok(o)
}

fn text(env: &mut JNIEnv, s: &JString) -> String {
    env.get_string(s).map(Into::into).unwrap_or_default()
}
fn bytes(env: &JNIEnv, b: &[u8]) -> jbyteArray {
    env.byte_array_from_slice(b)
        .map_or(std::ptr::null_mut(), |a| a.into_raw())
}

/// `sqlOpen(path, flags)`: the handle as a success result, or an error.
pub extern "system" fn sql_open(
    mut env: JNIEnv,
    _: JClass,
    path: JString,
    flags: jint,
) -> jbyteArray {
    let p = text(&mut env, &path);
    let b = match open(&p, flags) {
        Ok(c) => {
            let mut d = crate::lock(dbs());
            d.next += 1;
            let id = d.next;
            d.map.insert(id, Arc::new(Mutex::new(c)));
            let mut o = vec![0];
            o.extend(id.to_le_bytes());
            o
        }
        Err(e) => error(&e),
    };
    bytes(&env, &b)
}
/// `sqlClose(handle)`.
pub extern "system" fn sql_close(_: JNIEnv, _: JClass, id: jlong) {
    crate::lock(dbs()).map.remove(&id);
}
/// `sqlRun(handle, sql, args, mode)`.
pub extern "system" fn sql_run(
    mut env: JNIEnv,
    _: JClass,
    id: jlong,
    sql: JString,
    a: JByteArray,
    mode: jint,
) -> jbyteArray {
    let s = text(&mut env, &sql);
    let a = env.convert_byte_array(&a).ok().and_then(|b| args(&b));
    let db = crate::lock(dbs()).map.get(&id).cloned();
    let b = match (db, a) {
        (Some(db), Some(a)) => {
            let c = crate::lock(&db);
            run(&c, &s, &a, mode).unwrap_or_else(|e| error(&e))
        }
        _ => {
            let mut o = vec![1];
            o.extend(21i32.to_le_bytes());
            put(&mut o, b"database is closed");
            o
        }
    };
    bytes(&env, &b)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn round_trip() {
        let c = open(":memory:", 0x1000_0000).unwrap();
        run(&c, "CREATE TABLE t(a,b COLLATE LOCALIZED)", &[], 1).unwrap();
        let v = [Value::Integer(5), Value::Text("é".into())];
        let r = run(&c, "INSERT INTO t VALUES(?,?)", &v, 1).unwrap();
        assert_eq!((r[0], r[1], r[9]), (0, 1, 1));
        let r = run(&c, "SELECT * FROM t", &[], 0).unwrap();
        assert_eq!(r[1], 2);
        assert_eq!(r.last(), Some(&0));
        assert!(run(&c, "SELECT nope", &[], 0).is_err());
        assert_eq!(
            args(&[3, 1, 0, 0, 0, b'x']),
            Some(vec![Value::Text("x".into())])
        );
        assert_eq!(args(&[3, 9, 0, 0, 0]), None);
    }
}
