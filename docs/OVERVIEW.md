# One APK, end to end

## `droine build demo.apk`

1. **L0** opens the ZIP, rejects unsafe paths and bombs, decodes the manifest and `resources.arsc`.
2. **L4** checks `lib/*`. arm64-v8a libraries are packed and their imports compared with what Droine
   provides; an app with only other ABIs stops here with a structured error.
3. **L1** parses each `classes*.dex` (checksums verified) and translates all classes in parallel.
   Methods that cannot be translated become throwing stubs and are listed in the report.
4. **L1 `api`** compares every method and field reference with the framework jar and reports gaps.
5. **L6** packs `app.json`, `app.jar`, `base.apk`, the icon and (unless `--runtime shared`) the
   runtime, compresses with zstd, hashes, and appends the result to the stub.

## `demo_installer.exe`

6. The stub verifies the hash, stages files under `%LOCALAPPDATA%\Droine`, renames them into
   `apps\<package>` and `runtime\<version>`, and writes shortcuts and the uninstall entry.

## Launch

7. `droine-host.exe <app dir>` reads `app.json` and creates `data\<package>`. Thread 0 runs the
   window (**L5**); a second thread becomes Android's main thread.
8. **L2** loads `jvm.dll`, binds the native methods and calls `dev.droine.host.Main`.
9. **L3** prepares the main `Looper` and an input thread. The first resize event carries the window
   size, after which `Application.onCreate` and the launcher activity run.
10. `setContentView` inflates compiled XML: Java asks Rust for the decoded events and resources.
11. Invalidation schedules a frame: measure, layout, draw into a display list, `Native.submit`.
    The window thread rasterises it.
12. Mouse, wheel and keyboard become `MotionEvent`, `KeyEvent` and committed text on the looper.
13. When the last activity finishes, the looper ends and the host exits. An uncaught exception
    writes `data\<package>\crash\crash-*.txt` and ends the process with code 1.
