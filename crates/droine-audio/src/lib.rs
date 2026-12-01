//! Sound for apps: output, the microphone, and decoding of sound files.
//!
//! Samples are interleaved 16-bit PCM. Windows mixes the streams and converts their rates. With
//! `DROINE_HEADLESS` set, or without a device, streams run silently in real time; tests therefore
//! never use the microphone.
#![warn(missing_docs)]
#![allow(clippy::chunks_exact_to_as_chunks)]

#[cfg(windows)]
pub mod aac;
#[cfg(windows)]
pub mod camera;
mod decode;
#[cfg(windows)]
pub mod folders;
#[cfg(windows)]
pub mod location;
#[cfg(windows)]
pub mod thumbnail;
#[cfg(windows)]
pub mod video;
#[cfg(windows)]
mod wave;

pub use decode::{decode, Pcm};
use std::sync::{Arc, Condvar, Mutex, MutexGuard};
use std::time::{Duration, Instant};

fn lock<T>(m: &Mutex<T>) -> MutexGuard<'_, T> {
    m.lock().unwrap_or_else(|e| e.into_inner())
}
fn silent() -> bool {
    std::env::var_os("DROINE_HEADLESS").is_some()
}

/// A device that plays in real time without sound.
struct Clock {
    /// Frames passed before `since`.
    base: u64,
    since: Option<Instant>,
}
impl Clock {
    fn now(&self, rate: u32) -> u64 {
        self.base
            + self
                .since
                .map_or(0, |t| (t.elapsed().as_secs_f64() * rate as f64) as u64)
    }
}

enum Out {
    #[cfg(windows)]
    Wave(wave::Out),
    Null(Clock),
}
struct OutState {
    dev: Out,
    /// Frames handed to the device since the last flush.
    written: u64,
    paused: bool,
    closed: bool,
    volume: [f32; 2],
}

/// A playing stream. Methods may be called from any thread.
pub struct Output {
    rate: u32,
    channels: u16,
    capacity: u64,
    s: Mutex<OutState>,
    /// Wakes writers when the state changes.
    c: Condvar,
}

impl Output {
    /// Opens a paused stream that holds about `capacity` frames.
    pub fn open(rate: u32, channels: u16, capacity: u32) -> Arc<Output> {
        let channels = channels.clamp(1, 2);
        let rate = rate.clamp(4000, 192_000);
        #[allow(unused_mut)]
        let mut dev = Out::Null(Clock {
            base: 0,
            since: None,
        });
        #[cfg(windows)]
        if !silent() {
            match wave::Out::open(rate, channels) {
                Ok(w) => dev = Out::Wave(w),
                Err(e) => tracing::warn!("no sound output: error {e}"),
            }
        }
        Arc::new(Output {
            rate,
            channels,
            // Too small a buffer stutters on a desktop system.
            capacity: (capacity as u64).max(rate as u64 / 12),
            s: Mutex::new(OutState {
                dev,
                written: 0,
                paused: true,
                closed: false,
                volume: [1.0; 2],
            }),
            c: Condvar::new(),
        })
    }
    fn played(&self, s: &mut OutState) -> u64 {
        let p = match &mut s.dev {
            #[cfg(windows)]
            Out::Wave(w) => w.position(),
            Out::Null(c) => {
                let n = c.now(self.rate);
                // Starved: the clock waits for data.
                if n > s.written {
                    c.base = s.written;
                    c.since = c.since.map(|_| Instant::now());
                }
                n
            }
        };
        p.min(s.written)
    }
    /// Frames played since the last flush.
    pub fn position(&self) -> u64 {
        let mut s = lock(&self.s);
        self.played(&mut s)
    }
    /// Frames accepted since the last flush.
    pub fn written(&self) -> u64 {
        lock(&self.s).written
    }
    /// Writes samples; returns how many were taken. Blocks until all are, unless the stream is
    /// paused, flushed or closed meanwhile.
    pub fn write(&self, data: &[i16], block: bool) -> usize {
        let ch = self.channels as usize;
        let mut done = 0;
        let mut s = lock(&self.s);
        let mut expect = s.written;
        while done + ch <= data.len() {
            if s.closed || s.written != expect {
                break;
            }
            let queued = s.written - self.played(&mut s);
            let room = self.capacity.saturating_sub(queued) as usize;
            // Small pieces keep the wait short.
            let n = room
                .min((data.len() - done) / ch)
                .min(self.rate as usize / 50);
            if n == 0 || (queued > 0 && room < self.rate as usize / 100) {
                if !block || s.paused {
                    break;
                }
                s = self
                    .c
                    .wait_timeout(s, Duration::from_millis(4))
                    .map_or_else(|e| e.into_inner().0, |x| x.0);
                continue;
            }
            #[cfg(windows)]
            {
                let v = s.volume;
                if let Out::Wave(w) = &mut s.dev {
                    let scaled = data[done..done + n * ch]
                        .iter()
                        .enumerate()
                        .map(|(i, x)| (*x as f32 * v[i % ch]) as i16)
                        .collect();
                    if !w.write(scaled) {
                        break;
                    }
                }
            }
            done += n * ch;
            s.written += n as u64;
            expect = s.written;
        }
        done
    }
    /// Starts or continues.
    pub fn play(&self) {
        let mut s = lock(&self.s);
        if !s.paused || s.closed {
            return;
        }
        s.paused = false;
        match &mut s.dev {
            #[cfg(windows)]
            Out::Wave(w) => w.pause(false),
            Out::Null(c) => c.since = Some(Instant::now()),
        }
    }
    /// Holds playback.
    pub fn pause(&self) {
        let mut s = lock(&self.s);
        if s.paused {
            return;
        }
        s.paused = true;
        let rate = self.rate;
        match &mut s.dev {
            #[cfg(windows)]
            Out::Wave(w) => w.pause(true),
            Out::Null(c) => {
                c.base = c.now(rate);
                c.since = None;
            }
        }
        self.c.notify_all();
    }
    /// Drops what was not played yet and counts from zero.
    pub fn flush(&self) {
        let mut s = lock(&self.s);
        let paused = s.paused;
        match &mut s.dev {
            #[cfg(windows)]
            Out::Wave(w) => w.reset(paused),
            Out::Null(c) => {
                c.base = 0;
                c.since = (!paused).then(Instant::now);
            }
        }
        s.written = 0;
        self.c.notify_all();
    }
    /// Sets the volume of the left and right channel, 0 to 1.
    pub fn volume(&self, l: f32, r: f32) {
        lock(&self.s).volume = [l.clamp(0.0, 1.0), r.clamp(0.0, 1.0)];
    }
    /// Ends the stream.
    pub fn close(&self) {
        let mut s = lock(&self.s);
        s.closed = true;
        s.dev = Out::Null(Clock {
            base: 0,
            since: None,
        });
        self.c.notify_all();
    }
}

enum In {
    #[cfg(windows)]
    Wave(wave::In),
    Null(Instant, u64),
}
/// A recording stream.
pub struct Input {
    rate: u32,
    channels: u16,
    s: Mutex<Option<In>>,
}
impl Input {
    /// Starts recording. `None` if there is no microphone or Windows refuses it.
    pub fn open(rate: u32, channels: u16) -> Option<Arc<Input>> {
        let channels = channels.clamp(1, 2);
        #[allow(unused_mut)]
        let mut dev = silent().then(|| In::Null(Instant::now(), 0));
        #[cfg(windows)]
        if dev.is_none() {
            match wave::In::open(rate, channels) {
                Ok(w) => dev = Some(In::Wave(w)),
                Err(e) => tracing::warn!("no microphone: error {e}"),
            }
        }
        Some(Arc::new(Input {
            rate,
            channels,
            s: Mutex::new(Some(dev?)),
        }))
    }
    /// Takes recorded samples; returns how many. Waits for all of them if `block`, and gives up
    /// when the stream is closed.
    pub fn read(&self, out: &mut [i16], block: bool) -> usize {
        let ch = self.channels as usize;
        let mut done = 0;
        let mut last = Instant::now();
        while done < out.len() {
            let n = match &mut *lock(&self.s) {
                None => return done,
                #[cfg(windows)]
                Some(In::Wave(w)) => w.read(&mut out[done..]),
                Some(In::Null(t, taken)) => {
                    let total = (t.elapsed().as_secs_f64() * self.rate as f64) as u64 * ch as u64;
                    let n = (total.saturating_sub(*taken) as usize).min(out.len() - done);
                    out[done..done + n].fill(0);
                    *taken += n as u64;
                    n
                }
            };
            done += n;
            if n > 0 {
                last = Instant::now();
            } else if !block || last.elapsed() > Duration::from_secs(3) {
                // An unplugged microphone delivers nothing any more.
                break;
            } else {
                std::thread::sleep(Duration::from_millis(3));
            }
        }
        done
    }
    /// Ends recording.
    pub fn close(&self) {
        *lock(&self.s) = None;
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn quiet() -> Arc<Output> {
        std::env::set_var("DROINE_HEADLESS", "1");
        Output::open(48000, 2, 4800)
    }

    #[test]
    fn plays_in_real_time() {
        let o = quiet();
        o.play();
        let t = Instant::now();
        assert_eq!(o.write(&vec![0; 48000 / 5 * 2], true), 19200);
        let ms = t.elapsed().as_millis();
        assert!((60..1000).contains(&ms), "{ms}");
        std::thread::sleep(Duration::from_millis(300));
        assert_eq!(o.position(), 9600);
        o.flush();
        assert_eq!(o.position(), 0);
    }
    #[test]
    fn paused_stream_takes_only_its_capacity() {
        let o = quiet();
        assert!(o.write(&vec![0; 96000], true) <= 4800 * 2);
        assert_eq!(o.position(), 0);
        o.close();
        assert_eq!(o.write(&[0; 4], true), 0);
    }
    #[test]
    fn records_in_real_time() {
        std::env::set_var("DROINE_HEADLESS", "1");
        let i = Input::open(16000, 1).unwrap();
        let mut b = [1; 1600];
        assert_eq!(i.read(&mut b, true), 1600);
        assert_eq!(b, [0; 1600]);
        i.close();
        assert_eq!(i.read(&mut b, true), 0);
    }
}
