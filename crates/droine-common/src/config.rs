//! Settings from `config.toml`, overridden by the command line through the environment.
//!
//! The file lives at `%LOCALAPPDATA%\Droine\config.toml` (or `DROINE_CONFIG`). It uses a small
//! part of TOML: `[sections]`, `key = value` with strings, booleans and numbers, and `#` comments.

use std::collections::BTreeMap;
use std::path::PathBuf;

/// Android's shared folders and the Windows known folder each one opens by default.
pub const SHARED_FOLDERS: &[(&str, &str)] = &[
    ("DCIM", "Pictures"),
    ("Pictures", "Pictures"),
    ("Download", "Downloads"),
    ("Movies", "Videos"),
    ("Music", "Music"),
    ("Documents", "Documents"),
];

/// Everything the settings decide.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Config {
    /// Decode video with the graphics card where Windows can.
    pub hardware_acceleration: bool,
    /// Android's shared storage (`/sdcard`): shared by all apps.
    pub storage: PathBuf,
    /// Shared folders kept elsewhere on Windows, by Android name.
    pub folders: BTreeMap<String, PathBuf>,
}

/// A value of the file.
#[derive(Debug, Clone, PartialEq)]
enum Value {
    Text(String),
    Flag(bool),
    Number(i64),
}

/// Parsed file: (section, key) to value.
type Table = BTreeMap<(String, String), Value>;

fn parse(text: &str) -> Result<Table, String> {
    let mut t = Table::new();
    let mut section = String::new();
    for (n, line) in text.lines().enumerate() {
        let line = strip_comment(line).trim();
        if line.is_empty() {
            continue;
        }
        let bad = || format!("config.toml line {}: cannot read {line:?}", n + 1);
        if let Some(s) = line.strip_prefix('[') {
            section = s.strip_suffix(']').ok_or_else(bad)?.trim().to_string();
            continue;
        }
        let (k, v) = line.split_once('=').ok_or_else(bad)?;
        let (k, v) = (k.trim().trim_matches('"').to_string(), v.trim());
        let value = if let Some(s) = v.strip_prefix('"') {
            Value::Text(unescape(s.strip_suffix('"').ok_or_else(bad)?).ok_or_else(bad)?)
        } else if let Some(s) = v.strip_prefix('\'') {
            Value::Text(s.strip_suffix('\'').ok_or_else(bad)?.to_string())
        } else if v == "true" || v == "false" {
            Value::Flag(v == "true")
        } else {
            Value::Number(v.parse().map_err(|_| bad())?)
        };
        t.insert((section.clone(), k), value);
    }
    Ok(t)
}
/// The line without a `#` comment outside quotes.
fn strip_comment(line: &str) -> &str {
    let (mut quote, mut escaped) = (None, false);
    for (i, ch) in line.char_indices() {
        match (quote, ch) {
            (Some('"'), '\\') if !escaped => {
                escaped = true;
                continue;
            }
            (Some(q), c) if c == q && !escaped => quote = None,
            (None, '"' | '\'') => quote = Some(ch),
            (None, '#') => return &line[..i],
            _ => {}
        }
        escaped = false;
    }
    line
}
fn unescape(s: &str) -> Option<String> {
    let mut out = String::new();
    let mut it = s.chars();
    while let Some(c) = it.next() {
        if c != '\\' {
            out.push(c);
            continue;
        }
        out.push(match it.next()? {
            '\\' => '\\',
            '"' => '"',
            'n' => '\n',
            't' => '\t',
            _ => return None,
        });
    }
    Some(out)
}
fn quote(s: &str) -> String {
    format!("\"{}\"", s.replace('\\', "\\\\").replace('"', "\\\""))
}

/// Droine's own folder: `%LOCALAPPDATA%\Droine`.
pub fn droine_dir() -> Option<PathBuf> {
    std::env::var_os("LOCALAPPDATA")
        .or_else(|| std::env::var_os("HOME"))
        .map(|d| PathBuf::from(d).join("Droine"))
}
/// Where the settings file is.
pub fn path() -> Option<PathBuf> {
    match std::env::var_os("DROINE_CONFIG") {
        Some(p) => Some(PathBuf::from(p)),
        None => droine_dir().map(|d| d.join("config.toml")),
    }
}
/// Reads a switch given as on/off, true/false, yes/no or 1/0.
pub fn switch(v: &str) -> Option<bool> {
    match v.trim().to_ascii_lowercase().as_str() {
        "on" | "true" | "yes" | "1" => Some(true),
        "off" | "false" | "no" | "0" => Some(false),
        _ => None,
    }
}

impl Config {
    /// Built-in settings; `known` finds a Windows known folder such as "Pictures".
    pub fn defaults(known: &dyn Fn(&str) -> Option<PathBuf>) -> Config {
        Config {
            hardware_acceleration: true,
            storage: droine_dir()
                .unwrap_or_else(|| PathBuf::from("."))
                .join("storage"),
            folders: SHARED_FOLDERS
                .iter()
                .filter_map(|(a, w)| Some((a.to_string(), known(w)?)))
                .collect(),
        }
    }
    /// Settings from `text` on top of the defaults.
    pub fn from_text(
        text: &str,
        known: &dyn Fn(&str) -> Option<PathBuf>,
    ) -> Result<Config, String> {
        let mut c = Config::defaults(known);
        for ((section, key), v) in parse(text)? {
            match (section.as_str(), key.as_str(), v) {
                ("video", "hardware_acceleration", Value::Flag(b)) => c.hardware_acceleration = b,
                ("storage", "root", Value::Text(p)) if !p.is_empty() => {
                    c.storage = PathBuf::from(p)
                }
                ("storage", k, Value::Text(p)) => {
                    let Some((name, _)) = SHARED_FOLDERS
                        .iter()
                        .find(|(a, _)| a.eq_ignore_ascii_case(k))
                    else {
                        return Err(format!("config.toml: [storage] has no folder {k:?}"));
                    };
                    // An empty path keeps the folder in Droine's shared storage.
                    if p.is_empty() {
                        c.folders.remove(*name);
                    } else {
                        c.folders.insert(name.to_string(), PathBuf::from(p));
                    }
                }
                (s, k, _) => {
                    return Err(format!(
                        "config.toml: unknown or mistyped setting [{s}] {k}"
                    ))
                }
            }
        }
        Ok(c)
    }
    /// The settings file (if any) with the command line's overrides (`DROINE_HWACCEL`).
    pub fn load(known: &dyn Fn(&str) -> Option<PathBuf>) -> Result<Config, String> {
        let mut c = match path() {
            Some(p) if p.exists() => {
                let t = std::fs::read_to_string(&p).map_err(|e| format!("{}: {e}", p.display()))?;
                Config::from_text(&t, known)?
            }
            _ => Config::defaults(known),
        };
        if let Ok(v) = std::env::var("DROINE_HWACCEL") {
            c.hardware_acceleration =
                switch(&v).ok_or_else(|| format!("DROINE_HWACCEL={v}: use on or off"))?;
        }
        Ok(c)
    }
    /// The settings as a commented file.
    pub fn to_text(&self) -> String {
        let mut s = String::from(
            "# Droine settings. Options on the command line override them for one run.\n\n\
             [video]\n\
             # Decode video with the graphics card where Windows can (true), or with the\n\
             # processor only (false). `droine run --hwaccel on|off` overrides this.\n",
        );
        s += &format!("hardware_acceleration = {}\n\n", self.hardware_acceleration);
        s += "[storage]\n\
              # Android's shared storage (/sdcard), shared by all apps.\n";
        s += &format!("root = {}\n", quote(&self.storage.display().to_string()));
        s += "# Shared folders that open Windows folders instead. \"\" keeps one inside root.\n";
        for (name, _) in SHARED_FOLDERS {
            let p = self
                .folders
                .get(*name)
                .map_or(String::new(), |p| p.display().to_string());
            s += &format!("{name} = {}\n", quote(&p));
        }
        s
    }
    /// Where an Android shared folder is on Windows.
    pub fn folder(&self, name: &str) -> PathBuf {
        self.folders
            .get(name)
            .cloned()
            .unwrap_or_else(|| self.storage.join(name))
    }
    /// Writes the file with these settings unless one exists; returns its path.
    pub fn create_file(&self) -> Result<PathBuf, String> {
        let p = path().ok_or("LOCALAPPDATA is not set")?;
        if !p.exists() {
            if let Some(d) = p.parent() {
                std::fs::create_dir_all(d).map_err(|e| format!("{}: {e}", d.display()))?;
            }
            std::fs::write(&p, self.to_text()).map_err(|e| format!("{}: {e}", p.display()))?;
        }
        Ok(p)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn known(n: &str) -> Option<PathBuf> {
        Some(PathBuf::from(format!("C:\\Users\\u\\{n}")))
    }

    #[test]
    fn written_settings_read_back() {
        let mut c = Config::defaults(&known);
        c.hardware_acceleration = false;
        c.folders.remove("Music");
        c.folders
            .insert("Download".into(), PathBuf::from("D:\\My \"Files\"\\dl"));
        let back = Config::from_text(&c.to_text(), &known).unwrap();
        assert_eq!(back, c);
        assert_eq!(back.folder("Music"), c.storage.join("Music"));
        assert_eq!(back.folder("DCIM"), PathBuf::from("C:\\Users\\u\\Pictures"));
    }
    #[test]
    fn comments_and_mistakes() {
        let c = Config::from_text(
            "# top\n[video]\nhardware_acceleration = false # off\n[storage]\ndcim = 'E:\\Photos'\n",
            &known,
        )
        .unwrap();
        assert!(!c.hardware_acceleration);
        assert_eq!(c.folder("DCIM"), PathBuf::from("E:\\Photos"));
        assert!(Config::from_text("[video]\nhardware_acceleration = maybe\n", &known).is_err());
        assert!(Config::from_text("[storage]\nWindows = \"C:\\\\\"\n", &known).is_err());
        assert!(Config::from_text("[video]\nspeed = 1\n", &known).is_err());
    }
    #[test]
    fn switches() {
        assert_eq!(switch("ON"), Some(true));
        assert_eq!(switch("0"), Some(false));
        assert_eq!(switch("maybe"), None);
    }
}
