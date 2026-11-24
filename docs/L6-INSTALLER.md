# L6: `droine-installer`, `droine-installer-stub`

**Purpose.** One executable that installs one app for one user.
**Replaces in AOSP.** PackageManager installation.
**Inputs/Outputs.** Prepared app files in; `<apk>_installer.exe` out.

**Data structures.** `stub | zstd payload | length u64 | SHA-256 | "DROINEP1"`. The payload is a JSON
header (metadata, paths, sizes) followed by the files. If the file is Authenticode-signed the footer
is searched just before the certificate table.

**Algorithm.** Verify the hash, then stream into `stage-<pid>`, rename the runtime if new, move the
old app aside, rename the new one in, delete the old. Uninstall removes the app, its data if asked,
and runtimes no remaining app names. The uninstaller is the stub without payload; it continues from a
temporary copy because Windows cannot delete a running program.

**Public API.** `Builder`, `payload`, `header`, `install`, `uninstall`, `png_to_ico`, `Layout`.
Command line: `/S`, `/uninstall <pkg>`, `/purge`.
**Error model.** `InstallError`; silent mode exits with 1.
**Testing.** Unit tests (upgrade, purge, damage, traversal) and the end-to-end script.
**Known gaps.** The registry entry and `--sign` are untested; the temporary uninstaller copy stays in
`%TEMP%`; downgrades are allowed; the SHA-256 detects damage, it does not prove origin.
**References.** PE format, ICO format, Windows uninstall registry key.
