//! Error, logging and metadata types shared by every Droine layer.
#![forbid(unsafe_code)]
#![warn(missing_docs)]

use serde::{Deserialize, Serialize};

pub mod config;

/// A feature Droine does not implement. Reported, logged and tallied; never hidden.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, thiserror::Error)]
#[error("Unsupported: {api}: {reason} (see {tracking_doc})")]
pub struct Unsupported {
    /// The missing API, opcode or format.
    pub api: String,
    /// Why it is not available.
    pub reason: String,
    /// Document that tracks the gap.
    pub tracking_doc: String,
}

impl Unsupported {
    /// Creates an error tracked in `docs/COMPATIBILITY.md`.
    pub fn new(api: impl Into<String>, reason: impl Into<String>) -> Self {
        Self {
            api: api.into(),
            reason: reason.into(),
            tracking_doc: "docs/COMPATIBILITY.md".into(),
        }
    }
}

/// Metadata the builder passes to the installed app (`app.json`).
#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct AppMeta {
    /// Android package name.
    pub package: String,
    /// User-visible label.
    pub label: String,
    /// `android:versionName`.
    pub version_name: String,
    /// `android:versionCode`.
    pub version_code: u32,
    /// Launcher activity class.
    pub launcher_activity: String,
    /// Custom `Application` class, if any.
    pub application_class: Option<String>,
    /// Declared permissions.
    pub permissions: Vec<String>,
    /// `targetSdkVersion`.
    pub target_sdk: u32,
    /// Activities as (class, theme resource id).
    pub activities: Vec<(String, u32)>,
    /// Application theme resource id.
    pub theme: u32,
    /// Runtime version this package needs.
    pub runtime_version: String,
}

impl AppMeta {
    /// Returns true if `package` is safe as a single path component.
    pub fn valid_package(package: &str) -> bool {
        !package.is_empty()
            && package.len() < 200
            && package.split('.').all(|s| {
                s.starts_with(|c: char| c.is_ascii_alphabetic())
                    && s.chars().all(|c| c.is_ascii_alphanumeric() || c == '_')
            })
    }
}

/// Initialises logging on stderr; `DROINE_LOG` overrides the level.
pub fn init_logging() {
    let f =
        tracing_subscriber::EnvFilter::try_from_env("DROINE_LOG").unwrap_or_else(|_| "warn".into());
    let _ = tracing_subscriber::fmt()
        .with_env_filter(f)
        .with_writer(std::io::stderr)
        .try_init();
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn package_names_cannot_escape() {
        assert!(AppMeta::valid_package("com.example.app_1"));
        for bad in ["", "..", "a/b", "a\\b", "a..b", "c:", "a.1b", "a.b "] {
            assert!(!AppMeta::valid_package(bad), "{bad}");
        }
    }
}
