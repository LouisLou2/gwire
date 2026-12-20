# Test Golden Fixtures Provenance

These JSON files are deterministic Schema v1 static snapshots captured from local [`nowinandroid`](https://github.com/android/nowinandroid) builds and consumed by `GoldenFixtureTest`, `AnalysisEngineTest`, `GwireUiServerTest`, and Phase A/B tests in `gwire-core` / `gwire-cli`.

> **Strict Policy**: **NEVER hand-edit** any JSON file in this directory. Fixtures represent immutable external compiler/Gradle baselines (`collector == null` pre-Phase-A capture baselines). Any schema upgrade must remain backward-compatible with these files via `SnapshotCodec.decode(...)` unless regenerated cleanly from `nowinandroid`.

## Fixture Inventory

| File | SHA-256 | Size | Roots | Nodes / Edges | Notes |
| :--- | :--- | ---: | :--- | ---: | :--- |
| `nia-demo-debug.json` | `5bbda35c2693a2ce78b14e9e33f10febc27241fbe94acbc55c706d040b2c464c` | `641,196 B` | `:app:assembleDemoDebug` | `665` / `2,456` | Clean debug build baseline |
| `nia-demo-debug-coupled.json` | `00d7889356a85fa6c065073b9a895bcea52b21496bdf484613f947441af366dd` | `643,716 B` | `:app:assembleDemoDebug` | `665` / `2,467` | Synthetic coupled variant (`diff` baseline comparison) |
| `nia-prod-release.json` | `7687f0431fdfe1dfa883ec3e964b236ea021bc3b7882b5abd98d4fe0b5747194` | `1,432,738 B` | `:app:assembleProdRelease` | `1,021` / `5,706` | Larger release variant snapshot |

## Regeneration Commands

Run from `~/workspace/projects/nowinandroid` after building `gwire` (`./gradlew installDist` in `gwire`):

```bash
# Demo Debug fixture
/path/to/gwire/gwire-cli/build/install/gwire/bin/gwire snapshot :app:assembleDemoDebug --refresh \
  -o /path/to/gwire/gwire-core/src/test/resources/fixtures/nia-demo-debug.json

# Prod Release fixture
/path/to/gwire/gwire-cli/build/install/gwire/bin/gwire snapshot :app:assembleProdRelease --refresh \
  -o /path/to/gwire/gwire-core/src/test/resources/fixtures/nia-prod-release.json
```

When regenerating, verify SHA-256 digests (`sha256sum *.json`), update the table above, and run `mise exec -- ./gradlew test`.
