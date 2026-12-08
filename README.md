# panel-control / client-kindle

Kindle clients for the panel-control ecosystem. Device variants are folders; each speaks the [contract](https://github.com/panel-control/contract) to a server such as [ha-control](https://github.com/panel-control/ha-control). Overall picture: [vision](https://github.com/panel-control/homeassistant-panel/blob/main/docs/vision.md).

| Variant | Where | What |
|---|---|---|
| Kindle Paperwhite 5th gen (EY21) | [ey21/](ey21/README.md) | Control agent: KUAL extension with a small shell agent and the EY21 hardware layer, configured by a plain `config` file. |
| EY21 config booklet | [ey21/booklet/](ey21/booklet/README.md) | Optional library entry (Java) to edit `config` and start/stop the agent on the device. |

Hardware facts and probe outputs: [ey21/probe/](ey21/probe/README.md). How to probe a device safely: [docs/probing-devices.md](docs/probing-devices.md). Only the EY21 is supported so far; add another model as a sibling folder when it is needed.

Tests (run on the dev machine, they cannot run on the Kindle) drive the agent against the [server-reference](https://github.com/panel-control/server-reference) simulator, so it must be checked out next to this repo (`../server-reference`, future URL `git@github.com:panel-control/server-reference.git`): `uv venv .venv && uv pip install --python .venv/bin/python -e ../server-reference`, then `PATH=$PWD/.venv/bin:$PATH sh ey21/tests/run.sh`. Faults the real server cannot produce (429, 502, a 409 on demand, ...) come from its `fault` test hook.

## Reference implementations

- [contract](https://github.com/panel-control/contract): the wire spec, vendored here in `contract/`.
- [server-reference](https://github.com/panel-control/server-reference): the reference server and simulator; develop and test against it instead of a real Home Assistant.
- [client-reference](https://github.com/panel-control/client-reference): the normative client example. `ey21/` is the device-specific implementation of the same behavior in busybox shell; when they differ, client-reference is right.

## Contract

The wire contract and the golden fixtures are vendored from [panel-control/contract](https://github.com/panel-control/contract) into `contract/` at the tag in `contract.version`. Update with `sh sync-contract.sh` after changing the tag, verify with `sh sync-contract.sh --check`. Never edit `contract/` here.
