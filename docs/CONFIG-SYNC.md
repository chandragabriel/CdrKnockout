# Automatic config sync — 1.0.6

Replace the JAR and restart. Startup and /cdrko reload strictly parse config.yml and messages.yml, add absent keys from bundled defaults, and advance the reserved config-version from 1 to 2. Existing values (including false, zero, empty strings and lists), unknown keys and custom translations are retained. Explicit YAML null is treated as absent by Bukkit. Comments are handled by Bukkit YAML; formatting may change on migrated files. Exact originals are kept in config-backups/migration-*/.

Both files are parsed and merged in memory before any write. Backups of all changed existing files are made before replacement. Each file is replaced individually with AtomicYamlStorage (atomic move if supported); this is not a cross-file transaction. A failed write stops sync, and retry is idempotent. If a later file fails, an earlier file may already have migrated; backups remain available. Invalid YAML, unsupported config-version or section/value conflicts reject sync without overwriting either file. Startup fails on sync error; reload reports an error before applying runtime settings. No changes to license, statistics, knockout persistence or player data.

Console statuses: CONFIG_SYNC CREATED, MIGRATED, BACKUP, UP_TO_DATE or FAILED. No backup or write for unchanged files. Java custom HUD flags are added but remain disabled until a Java pack is installed; Bedrock is not a custom HUD target.

Rollback: stop server, copy the desired exact backup files back to the data directory, and install the compatible older JAR. Do not delete the license or player data. Use /cdrko reload only after fixing YAML errors.
