# Formal Specifications (TLA+)

Exhaustive state-machine specifications for HaltNow's critical logic, checked with the TLA+ model checker (TLC).

## Running

Requires Java (already installed for Gradle):

```bash
./spec/check.sh
```

To check a single specification:

```bash
./spec/check.sh TimeDelay
```

`check.sh` downloads `tla2tools.jar` once into `spec/.tools/` (gitignored) and verifies its SHA-256 checksum.

## Specifications

- `TimeDelay.tla` — Core Time Delay queue: one app rule (`BLOCKED` / `LIMITED` / `ALLOWED`), mutable Time Delay, `Waiting changes`, `Cancel`, and time progression. Verifies `TypeOK`, `PendingValid`, `NoImmediateLoosening`, and `DelayRespected`.
