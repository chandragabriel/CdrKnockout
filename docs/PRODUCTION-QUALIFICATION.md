# CdrKnockout 1.1.0-RC6 — production gate

CI regression evidence is not a live certification. Run the candidate on an isolated, licensed test installation with disposable player data and the same Paper 1.21.11 build, Java 21 and protection/grave plugin versions as production. Keep existing production JAR/data backed up. Custom Java HUD is optional.

## Record environment

- Exact JAR SHA-256, Paper build, Java version, hardware, disk, plugin versions and config.
- Baseline RC5 or current production measurements; test RC6 under equivalent conditions.
- Capture console logs and /cdrko doctor before and after. Doctor intentionally warns live qualification is not certified.

## Mandatory live cases (initial status: NOT RUN)

| ID | Scenario | Required evidence |
|---|---|---|
| KO-01 | lethal damage, countdown, revive, execution, giveup, totem | correct KO/death events, unchanged inventory until real death |
| KO-02 | relog, restart, offline timer, missing world, rejected/redirected recovery teleport | actual anchor respected, no unauthorized teleport, correct timer |
| RP-01 | Disconnect while KO, log in slowly via AuthMe, stay in lobby, return via CdrVpRTP before and after resume limit | No forced RP teleport or death in lobby. Restore at actual destination once. Expired KO resolves only in RP |
| RP-02 | PlayerCarry before login, healthy carry, KO mid-carry, managed carry, drop and rejoin | No stale mounts, duplicate transfers or speed leaks |
| CA-01 | carry, shift release, damage, death, disconnect, reload | no orphan passenger, correct anchor, speed restored |
| CA-02 | dismount, border, portal, flight, vehicle, obstruction, another passenger | no prohibited movement or stuck pose |
| LO-01 | full/partial inventory, stack metadata, armor/offhand, PDC denylist | exact item totals, no unintended deposit |
| LO-02 | rapid click, stale GUI, drag/shift/hotbar, concurrent actors, revive/death/quit before transfer | one valid transfer or none, GUI closes |
| RG-01 | WorldGuard named regions, virtual region sets, GP claims, boundary movement, disabled hooks | deny per configured policy; no bypass on hook failure |
| AX-01 | real death following loot/carry | AxGraves holds only remaining items, no duplicate grave |
| CR-01 | isolated process kill after prepare, debit, credit, each independent player save, before journal completion | pending evidence retained when incomplete; compare both disk inventories; manual reconciliation only |
| CR-02 | disk-full/permission failure, malformed KO YAML, restart | original files retained; appropriate latch/failure; no unsafe replay |
| PF-01 | idle, 30 players, 100 players or agreed actual max, concurrent KO/loot | spark MSPT p50/p95/p99, TPS, GC, disk latency, no recurring exceptions |
| HUD-01 | no resource pack, Java pack loaded if used, alternate GUI scales | readable progress and no stale glyphs; HUD optional |

Each case must have PASS/FAIL, date, tester and evidence path. Missing evidence stays NOT RUN. Run a sustained staging soak (at least 60 minutes at representative load), with a documented baseline and acceptable regression limits agreed by operator. No universal MSPT claim. Per-loot synchronous player saves must be measured; reject production looting if storage stalls are excessive.

## Release decision

HOLD on missing/failed mandatory cases, unresolved journal, item mismatch, protection bypass, stuck state, or material performance regression. Disable carry/looting in production until qualified. No automated Stable tag from CI. Only after all applicable gates pass, record results and publish a separately reviewed Stable release. For incident recovery see RECOVERY-RC2.md.
