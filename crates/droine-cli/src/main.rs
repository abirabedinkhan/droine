//! The `droine` command line tool.
#![forbid(unsafe_code)]

mod build;
mod commands;

use clap::{Parser, Subcommand};
use std::path::PathBuf;

#[derive(Parser)]
#[command(version, about = "Runs Android apps on Windows without an emulator")]
struct Cli {
    #[command(subcommand)]
    cmd: Cmd,
}

#[derive(Subcommand)]
enum Cmd {
    /// Translate an APK into a Windows installer.
    Build {
        /// APK to translate.
        apk: PathBuf,
        /// Output directory.
        #[arg(short, long, default_value = ".")]
        out: PathBuf,
        /// `bundled` carries the runtime; `shared` needs it to be installed already.
        #[arg(long, default_value = "bundled", value_parser = ["bundled", "shared"])]
        runtime: String,
        /// Write a JSON compatibility report.
        #[arg(long)]
        report: Option<PathBuf>,
        /// Sign with signtool and this PFX (password in DROINE_SIGN_PASSWORD).
        #[arg(long)]
        sign: Option<PathBuf>,
    },
    /// Translate and run an APK without installing it.
    Run {
        /// APK to run.
        apk: PathBuf,
        /// Decode video with the graphics card (on) or the processor only (off); overrides
        /// config.toml for this run.
        #[arg(long, value_name = "on|off", value_parser = ["on", "off"])]
        hwaccel: Option<String>,
        /// Settings file to use instead of %LOCALAPPDATA%\Droine\config.toml.
        #[arg(long, value_name = "FILE")]
        config: Option<PathBuf>,
    },
    /// Show the settings and where config.toml is; writes the file if there is none.
    Config,
    /// Check that everything Droine needs is present.
    Doctor,
    /// Show what an APK contains and whether it can work.
    Inspect {
        /// APK or, with --dex, a DEX file.
        file: PathBuf,
        /// List DEX classes and methods.
        #[arg(long)]
        dex: bool,
        /// With --dex, disassemble method bodies.
        #[arg(long, requires = "dex")]
        disasm: bool,
    },
    /// Translate DEX code to a jar (for debugging the translator).
    Translate {
        /// APK or DEX files.
        #[arg(required = true)]
        files: Vec<PathBuf>,
        /// Output jar.
        #[arg(short)]
        o: PathBuf,
    },
}

type Res<T = ()> = Result<T, Box<dyn std::error::Error>>;

fn main() -> std::process::ExitCode {
    droine_common::init_logging();
    let r = match Cli::parse().cmd {
        Cmd::Inspect { file, dex, disasm } => commands::inspect(&file, dex, disasm),
        Cmd::Build {
            apk,
            out,
            runtime,
            report,
            sign,
        } => build::build(
            &apk,
            &build::Options {
                out_dir: out,
                shared: runtime == "shared",
                report,
                sign,
            },
        ),
        Cmd::Run {
            apk,
            hwaccel,
            config,
        } => {
            // The app process reads these; so does an installed app, from config.toml alone.
            if let Some(c) = config {
                std::env::set_var("DROINE_CONFIG", c);
            }
            if let Some(h) = hwaccel {
                std::env::set_var("DROINE_HWACCEL", h);
            }
            match droine_common::config::Config::load(&commands::known) {
                Ok(_) => build::run(&apk),
                Err(e) => Err(e.into()),
            }
        }
        Cmd::Config => commands::config(),
        Cmd::Doctor => build::doctor(),
        Cmd::Translate { files, o } => commands::translate(&files, &o),
    };
    match r {
        Ok(()) => std::process::ExitCode::SUCCESS,
        Err(e) => {
            eprintln!("error: {e}");
            std::process::ExitCode::FAILURE
        }
    }
}
