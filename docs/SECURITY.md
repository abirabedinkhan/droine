# Security

**Translated apps are not sandboxed.** They are ordinary JVM code in a process with the user's
rights: they can read and write the user's files, start programs and use the network whatever their
manifest says. Android permissions gate only Droine's own APIs. Treat an APK like an `.exe`.

| Topic | State |
|---|---|
| Zip slip, bombs | Entry names and sizes validated in L0; payload paths validated again at install |
| Parser robustness | No unsafe in parsers; property tests; not fuzzed at length |
| APK origin | Signatures are not verified; the build warns |
| Installer integrity | SHA-256 over the payload, checked before anything is written. Anyone can recompute it: sign with `--sign` for origin |
| Privileges | Per-user paths and HKCU only; never requests elevation |
| Package names | Restricted to `[A-Za-z0-9_.]`, so they are safe as folder names |
| Permissions | Dangerous permissions need a native Yes/No answer defaulting to No; grants persist per app |
| Links | Opening a browser asks first and accepts http(s) only |
| Preferences XML | DOCTYPE disallowed (no XXE) |
| Network, telemetry | Droine itself makes no requests. `xtask` downloads are pinned by SHA-256 |
| Native code | Interpreted but not confined: guest pointers are host pointers, so a bug in an app's library can corrupt or crash the process. `System.load` is limited to the app's own libraries |
| Crash reports and logs | Local files in the app's data folder; they may contain app data |

Planned: run the host in an AppContainer.
