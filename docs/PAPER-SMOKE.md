# Isolated Paper runtime smoke — RC6

This harness tests the exact RC6 artifact from successful run 52072591528 (SHA-256 checked before startup). No plugin code or version changes. Run Actions → Paper runtime smoke (isolated RC6) → Run workflow on the branch containing RC6. Read https://www.minecraft.net/eula and explicitly tick acceptance before starting the disposable test server. Optional Paper build ID pins a stable 1.21.11 build; blank selects the latest stable 1.21.11 build. Official Paper Fill v3 metadata and SHA-256 are verified, no fallback to another Minecraft version.

The runner starts an isolated localhost server with Java 21, no production data, no connected clients, and a newly generated legitimate license. It checks clean boot and doctor, additive config migration, invalid-config rejection, restart and license preservation, synthetic pending journal detection, and malformed KO storage rejection. Four separate server starts. Logs and machine-readable case statuses are uploaded even on failure when available. The pending file is deliberately synthetic; no actual loot transaction or crash is performed. No player inventories are touched.

This does NOT qualify player gameplay, visual HUD, third-party protection or AxGraves, transfer interruption, or player-load performance. These remain NOT_RUN; Stable remains HOLD until the production qualification checklist is satisfied. Do not install extra plugins in this runner or reuse a production server folder. For local operation use a new directory and explicitly pass --accept-eula to tools/paper_smoke.py with local Paper and RC6 jars.

Paper download reference: https://docs.papermc.io/misc/downloads-service/

## RC6 evidence • 27 December 2026

[GitHub Actions run 52073452873](https://github.com/chandragabriel/CdrKnockout/actions/runs/52073452873) passed all six checks on Paper 1.21.11 build 133 with Java 21. The earlier test stopped at an inline-only YAML matcher. The corrected harness accepts both inline and block lists and verifies custom gateway and lobby entries survive migration.

| Binary | SHA-256 |
| --- | --- |
| CdrKnockout 1.1.0-RC6 from run 52072591528 | 0c221a1b736e7148b17c13de7082404eb96587bd2eef6c0b6c9ae97a5ce77456 |
| Paper 1.21.11 build 133 | 2b1e11c038d4ea44d7932c3bbd00c41b120f7e5b7824dd008fdc4dd18e5e8db1 |

PASS — BOOT, CONFIG_MIGRATION_RELOAD, INVALID_CONFIG_REJECT, CLEAN_RESTART, PENDING_JOURNAL_RESTART, MALFORMED_KO_STORAGE.

Stable remains on hold. See [production qualification](PRODUCTION-QUALIFICATION.md) for player and server integration checks.
