# CLAUDE.md

Kindle clients (device variants as folders). Part of the multi-repo panel-control ecosystem: vision in https://github.com/panel-control/homeassistant-panel/blob/main/docs/vision.md. This repo depends only on the contract (vendored in `contract/`, never edited here, update via `sh sync-contract.sh`) and never imports another module. KISS/YAGNI.

See README.md for commands. Device work on the EY21: `ey21/keep-awake.sh <host> on` first (and `off` at the end), install the booklet with `ey21/deploy-booklet.sh` (runs MRPI over SSH and opens the booklet), see and drive the UI with `ey21/screenshot.sh` and `ey21/tap.sh`; details in ey21/README.md "Screenshot and tap".

Tests (`ey21/tests/`) run the agent against ../server-reference (sibling checkout, installed editable into `.venv`; future URL git@github.com:panel-control/server-reference.git), using its `--request-log`, `enable` and `fault` hooks; there is no mock server here. Normative client example: client-reference; ey21 is the device-specific implementation.
