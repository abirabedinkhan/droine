//! Where the computer is, as Windows' location service tells it.

use windows::Devices::Geolocation::{GeolocationAccessStatus, Geolocator, PositionAccuracy};

/// A position: latitude and longitude in degrees, altitude in metres, accuracy radius in metres,
/// and the time of the fix in milliseconds since 1970.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct Fix {
    /// Degrees north.
    pub latitude: f64,
    /// Degrees east.
    pub longitude: f64,
    /// Metres above sea level, if known.
    pub altitude: Option<f64>,
    /// Metres.
    pub accuracy: f64,
    /// Milliseconds since 1970.
    pub time: i64,
}

/// Asks Windows for the position; waits up to its own time limit. None if the user turned the
/// location service off for apps, or it has no answer. Tests never ask.
pub fn current() -> Option<Fix> {
    if crate::silent() {
        return Some(Fix {
            latitude: 23.8103,
            longitude: 90.4125,
            altitude: None,
            accuracy: 50.0,
            time: now(),
        });
    }
    crate::video::start();
    let ask = || -> windows::core::Result<Option<Fix>> {
        if Geolocator::RequestAccessAsync()?.get()? != GeolocationAccessStatus::Allowed {
            return Ok(None);
        }
        let g = Geolocator::new()?;
        g.SetDesiredAccuracy(PositionAccuracy::High)?;
        let c = g.GetGeopositionAsync()?.get()?.Coordinate()?;
        let p = c.Point()?.Position()?;
        // DateTime counts 100 ns steps since 1601.
        let t = c
            .Timestamp()
            .map(|d| d.UniversalTime / 10_000 - 11_644_473_600_000)
            .unwrap_or_else(|_| now());
        Ok(Some(Fix {
            latitude: p.Latitude,
            longitude: p.Longitude,
            altitude: (p.Altitude != 0.0).then_some(p.Altitude),
            accuracy: c.Accuracy().unwrap_or(100.0),
            time: t,
        }))
    };
    ask()
        .map_err(|e| tracing::warn!("location: {e}"))
        .ok()
        .flatten()
}
fn now() -> i64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map_or(0, |d| d.as_millis() as i64)
}

#[cfg(test)]
mod tests {
    #[test]
    fn fixed_without_device() {
        std::env::set_var("DROINE_HEADLESS", "1");
        let f = super::current().unwrap();
        assert!(f.latitude.abs() <= 90.0 && f.longitude.abs() <= 180.0 && f.time > 0);
    }
}
