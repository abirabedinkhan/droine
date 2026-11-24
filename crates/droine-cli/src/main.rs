//! The `droine` command line tool.
#![forbid(unsafe_code)]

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
