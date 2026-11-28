"""READ-ONLY manufacturer-level diagnostics (UDS / ISO 14229), the layer Mitsubishi's own dealer tool
(MUT-III) is built on top of. Generic OBD-II (obd.py) only exposes a small, standard set of readings;
real ECUs usually answer far more if you ask in their own extended session - this is how to ask.

Background, from docs/RESEARCH.md: Mitsubishi's MUT-III SE software organises each ECU's diagnostics as
services and "local identifiers" over CAN, which is standard UDS/KWP2000 underneath (the open-source
i-MiEV reverse-engineering project confirms this: each module gets a fixed CAN id pair, e.g. a body
module at 0x7A0/0x7A1, and its own 0x30 IoControlByLocalIdentifier "Actuator Test" entries). Nobody has
published Mitsubishi's own identifier list for this engine ECU. What follows is deliberately the SAFE
half only:

  - 0x10 DiagnosticSessionControl (ask to open an "extended" session - more data becomes available)
  - 0x22 ReadDataByIdentifier (ask for a two-byte identifier's value - read only, never changes anything)

This module contains NO WriteDataByIdentifier (0x2E), NO IoControlByLocalIdentifier (0x30 - this is the
service an "actuator test" uses, e.g. forcing the radiator fan on) and NO RoutineControl (0x31). Those are
real, standard services and the app's existing raw-request box (Advanced tab) can already send any hex
you type - that door is deliberately left to you, manually, one command at a time, not automated here.
"""
from __future__ import annotations

from .transport import NoData, Transport, TransportError

SESSION_DEFAULT, SESSION_EXTENDED = 0x01, 0x03
NRC_TEXT = {
    0x10: "general reject", 0x11: "service not supported", 0x12: "sub-function not supported",
    0x13: "wrong message length/format", 0x22: "conditions not correct", 0x31: "request out of range",
    0x33: "security access denied", 0x7E: "sub-function not supported in this session",
    0x7F: "service not supported in this session",
}

# A short, well-known starting list: standard ISO 14229-1 Annex F identifiers most ECUs recognise,
# plus common OBD-adjacent ones. Not Mitsubishi-specific - nobody has published that list for this ECU.
COMMON_DIDS = {
    0xF190: "VIN", 0xF18C: "ECU serial number", 0xF180: "Boot software ID", 0xF181: "App software ID",
    0xF182: "App data ID", 0xF183: "Boot data ID", 0xF187: "Spare part number", 0xF188: "ECU SW number",
    0xF18A: "System supplier ID", 0xF191: "HW version", 0xF192: "System supplier ECU HW number",
    0xF193: "System supplier ECU HW version", 0xF194: "System supplier ECU SW number",
    0xF195: "System supplier ECU SW version", 0xF198: "Repair shop code", 0xF199: "Programming date",
    0xF19E: "ODX file identifier",
}


def open_session(t: Transport, level: int = SESSION_EXTENDED) -> str:
    """0x10: ask for a diagnostic session. Positive reply is 0x50; returns a short status string."""
    resp = t.request(bytes([0x10, level]))
    for r in resp:
        if r and r[0] == 0x50:
            return "session open" + (f" (echoed level 0x{r[1]:02X})" if len(r) > 1 else "")
        if r and r[0] == 0x7F:
            code = r[2] if len(r) > 2 else 0
            raise TransportError(f"ECU refused: {NRC_TEXT.get(code, f'NRC 0x{code:02X}')}")
    raise NoData("no session response")


def read_did(t: Transport, did: int) -> dict:
    """0x22: read one identifier. Always returns a dict describing the outcome - never raises for a
    normal negative response (that just means this ECU doesn't have that identifier)."""
    try:
        resp = t.request(bytes([0x22, (did >> 8) & 0xFF, did & 0xFF]))
    except NoData:
        return {"did": did, "ok": False, "detail": "no reply"}
    for r in resp:
        if len(r) >= 3 and r[0] == 0x62 and (r[1] << 8 | r[2]) == did:
            return {"did": did, "ok": True, "data": r[3:].hex(" ").upper(),
                     "text": _printable(r[3:]), "label": COMMON_DIDS.get(did, "")}
        if r and r[0] == 0x7F:
            code = r[2] if len(r) > 2 else 0
            return {"did": did, "ok": False, "detail": NRC_TEXT.get(code, f"NRC 0x{code:02X}")}
    return {"did": did, "ok": False, "detail": "unrecognised reply"}


def _printable(data: bytes) -> str:
    text = data.rstrip(b"\x00").decode("ascii", "replace")
    return text if text.isprintable() and text.strip() else ""


def sweep(t: Transport, dids: list[int], delay_each=lambda: None) -> list[dict]:
    """Read several identifiers in turn. `delay_each` is called between requests (the GUI uses it to
    pace requests so this never floods the car's bus); a plain loop is fine for tests."""
    out = []
    for did in dids:
        out.append(read_did(t, did))
        delay_each()
    return out
