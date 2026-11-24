# L0: `droine-apk`

**Purpose.** Read an untrusted APK safely.
**Replaces in AOSP.** `androidfw` resource parsing, PackageParser.
**Inputs/Outputs.** APK bytes in; `Apk` with `Manifest`, `arsc::Table`, entry access out.

**Data structures.** `raw::Chunk` (kind, header size, data), `StringPool`, `Value` (`Res_value`),
`arsc::Config`, `Entry::{Simple, Bag}`.

**Algorithm.** Chunks are split by their size field with every offset checked. AXML becomes a flat
event list, attributes carrying their resource id from the resource map. The table keeps all variants
of a resource; lookup filters those the device contradicts and takes the largest rank (language,
region, smallest width, size, layout, orientation, night, density, SDK). Dense, sparse, 16-bit-offset
and compact entries are read. Icons follow adaptive-icon foregrounds to a PNG.

**Public API.** `Apk::open`, `read`, `dex_names`, `abis`, `label`, `icon_png`; `axml::parse`;
`Table::{parse, get, resolve, string, name, find}`.

**Error model.** `ApkError`; no panics. Limits: 1 GiB per entry, 4 GiB in total, ratio 500 for large
entries, 200 000 entries. Names with `..`, `\`, `:`, NUL or a leading `/` are refused.

**Testing.** proptest never-panics for all three parsers, a traversal test, the demo APK.

**Known gaps.** Signatures are only detected. Adaptive icons made of vectors give no icon. Overlays,
shared-library package ids and string styles are ignored. 3-letter languages never match.

**References.** `frameworks/base/libs/androidfw/include/androidfw/ResourceTypes.h`,
<https://source.android.com/docs/security/features/apksigning>.
