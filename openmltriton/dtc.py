"""Offline trouble-code database.

NO factory chart for the ML Triton 4G64 was found. Three tiers, always shown to the user:
  MITSUBISHI  - Mitsubishi MPI service-manual chart for the sister 4G9 petrol engine (group 13C)
  STANDARD    - generic OBD-II (SAE J2012) meanings, written from general knowledge, short wording
  UNVERIFIED  - third-party lists of Mitsubishi-specific P1 codes; sources conflict
"""
from __future__ import annotations

MITSUBISHI_SOURCE = "https://www.slideshare.net/xyzruan/13-c-multipoint-fuel-injection-mpi-4g9"

MITSUBISHI = {
    "P0100": "Air flow sensor system", "P0105": "Barometric pressure sensor system",
    "P0110": "Intake air temperature sensor system", "P0115": "Engine coolant temperature sensor system",
    "P0120": "Throttle position sensor system", "P0125": "Feedback system",
    "P0130": "Oxygen sensor (front) system, sensor 1", "P0135": "Oxygen sensor heater (front), sensor 1",
    "P0136": "Oxygen sensor (rear) system, sensor 2", "P0141": "Oxygen sensor heater (rear), sensor 2",
    "P0170": "Abnormal fuel system", "P0201": "No. 1 injector system", "P0202": "No. 2 injector system",
    "P0203": "No. 3 injector system", "P0204": "No. 4 injector system",
    "P0300": "Ignition coil (power transistor) system", "P0301": "No. 1 cylinder misfire detected",
    "P0302": "No. 2 cylinder misfire detected", "P0303": "No. 3 cylinder misfire detected",
    "P0304": "No. 4 cylinder misfire detected", "P0325": "Detonation (knock) sensor system",
    "P0335": "Crank angle sensor system", "P0340": "Camshaft position sensor system",
    "P0403": "EGR valve system", "P0420": "Catalyst malfunction",
    "P0443": "Purge control solenoid valve system", "P0500": "Vehicle speed sensor system",
    "P0505": "Idle speed control system", "P0551": "Power steering fluid pressure switch system",
    "P1603": "Battery backup line system", "P1610": "Immobilizer system",
}

UNVERIFIED = {
    "P1300": "Ignition timing adjustment circuit",
    "P1400": "Manifold pressure / differential pressure sensor circuit",
    "P1500": "Alternator (generator) FR terminal circuit",
}


STANDARD: dict[str, str] = {}


def _add(block: str):
    for line in block.strip().splitlines():
        code, text = line.strip().split(" ", 1)
        STANDARD[code] = text


_add("""
P0010 Intake cam timing actuator circuit, bank 1
P0011 Intake cam timing over-advanced, bank 1
P0012 Intake cam timing over-retarded, bank 1
P0016 Crank / cam position correlation, bank 1 sensor A
P0030 O2 sensor heater control circuit B1S1
P0031 O2 sensor heater circuit low B1S1
P0032 O2 sensor heater circuit high B1S1
P0036 O2 sensor heater control circuit B1S2
P0037 O2 sensor heater circuit low B1S2
P0038 O2 sensor heater circuit high B1S2
P0068 MAP/MAF to throttle position correlation
P0100 Mass air flow circuit
P0101 Mass air flow range/performance
P0102 Mass air flow circuit low
P0103 Mass air flow circuit high
P0104 Mass air flow circuit intermittent
P0105 Manifold / barometric pressure circuit
P0106 Manifold / barometric pressure range/performance
P0107 Manifold / barometric pressure circuit low
P0108 Manifold / barometric pressure circuit high
P0109 Manifold / barometric pressure circuit intermittent
P0110 Intake air temperature circuit
P0111 Intake air temperature range/performance
P0112 Intake air temperature circuit low
P0113 Intake air temperature circuit high
P0114 Intake air temperature circuit intermittent
P0115 Coolant temperature circuit
P0116 Coolant temperature range/performance
P0117 Coolant temperature circuit low
P0118 Coolant temperature circuit high
P0119 Coolant temperature circuit intermittent
P0120 Throttle position sensor A circuit
P0121 Throttle position sensor A range/performance
P0122 Throttle position sensor A circuit low
P0123 Throttle position sensor A circuit high
P0124 Throttle position sensor A intermittent
P0125 Coolant too cold for closed-loop fuel control
P0128 Coolant below thermostat regulating temperature
P0130 O2 sensor circuit B1S1
P0131 O2 sensor low voltage B1S1
P0132 O2 sensor high voltage B1S1
P0133 O2 sensor slow response B1S1
P0134 O2 sensor no activity B1S1
P0135 O2 sensor heater circuit B1S1
P0136 O2 sensor circuit B1S2
P0137 O2 sensor low voltage B1S2
P0138 O2 sensor high voltage B1S2
P0139 O2 sensor slow response B1S2
P0140 O2 sensor no activity B1S2
P0141 O2 sensor heater circuit B1S2
P0170 Fuel trim fault, bank 1
P0171 System too lean, bank 1
P0172 System too rich, bank 1
P0200 Injector circuit
P0201 Injector circuit, cylinder 1
P0202 Injector circuit, cylinder 2
P0203 Injector circuit, cylinder 3
P0204 Injector circuit, cylinder 4
P0217 Engine over-temperature
P0219 Engine over-speed
P0220 Throttle / pedal position sensor B circuit
P0221 Throttle / pedal position sensor B range/performance
P0222 Throttle / pedal position sensor B circuit low
P0223 Throttle / pedal position sensor B circuit high
P0230 Fuel pump primary circuit
P0261 Injector 1 circuit low
P0262 Injector 1 circuit high
P0264 Injector 2 circuit low
P0265 Injector 2 circuit high
P0267 Injector 3 circuit low
P0268 Injector 3 circuit high
P0270 Injector 4 circuit low
P0271 Injector 4 circuit high
P0300 Random / multiple cylinder misfire
P0301 Misfire, cylinder 1
P0302 Misfire, cylinder 2
P0303 Misfire, cylinder 3
P0304 Misfire, cylinder 4
P0313 Misfire detected with low fuel
P0315 Crankshaft position variation not learned
P0325 Knock sensor 1 circuit
P0326 Knock sensor 1 range/performance
P0327 Knock sensor 1 circuit low
P0328 Knock sensor 1 circuit high
P0335 Crankshaft position sensor A circuit
P0336 Crankshaft position sensor A range/performance
P0337 Crankshaft position sensor A circuit low
P0338 Crankshaft position sensor A circuit high
P0339 Crankshaft position sensor A intermittent
P0340 Camshaft position sensor A circuit
P0341 Camshaft position sensor A range/performance
P0342 Camshaft position sensor A circuit low
P0343 Camshaft position sensor A circuit high
P0344 Camshaft position sensor A intermittent
P0350 Ignition coil primary/secondary circuit
P0351 Ignition coil A circuit
P0352 Ignition coil B circuit
P0353 Ignition coil C circuit
P0354 Ignition coil D circuit
P0400 EGR flow
P0401 EGR flow insufficient
P0402 EGR flow excessive
P0403 EGR control circuit
P0404 EGR control range/performance
P0405 EGR sensor A circuit low
P0406 EGR sensor A circuit high
P0420 Catalyst efficiency below threshold, bank 1
P0421 Warm-up catalyst efficiency below threshold, bank 1
P0440 Evaporative emission system
P0441 Evap incorrect purge flow
P0442 Evap small leak
P0443 Evap purge valve circuit
P0444 Evap purge valve circuit open
P0445 Evap purge valve circuit shorted
P0446 Evap vent control circuit
P0450 Evap pressure sensor
P0451 Evap pressure sensor range/performance
P0452 Evap pressure sensor low
P0453 Evap pressure sensor high
P0455 Evap large leak
P0456 Evap very small leak
P0457 Evap leak (fuel cap loose/off)
P0480 Cooling fan 1 control circuit
P0481 Cooling fan 2 control circuit
P0500 Vehicle speed sensor A
P0501 Vehicle speed sensor A range/performance
P0502 Vehicle speed sensor A circuit low
P0503 Vehicle speed sensor A intermittent/high
P0505 Idle air control system
P0506 Idle speed lower than expected
P0507 Idle speed higher than expected
P0510 Closed throttle position switch
P0550 Power steering pressure sensor circuit
P0551 Power steering pressure sensor range/performance
P0552 Power steering pressure sensor circuit low
P0553 Power steering pressure sensor circuit high
P0560 System voltage
P0561 System voltage unstable
P0562 System voltage low
P0563 System voltage high
P0600 Serial communication link
P0601 Engine computer memory checksum error
P0602 Engine computer programming error
P0603 Engine computer keep-alive memory error
P0604 Engine computer RAM error
P0605 Engine computer ROM error
P0606 Engine computer processor fault
P0620 Generator control circuit
P0622 Generator field terminal circuit
P0627 Fuel pump control circuit open
P0630 VIN not programmed or mismatched
P0638 Throttle actuator range/performance
P0641 Sensor reference voltage A circuit
P0645 A/C clutch relay control circuit
P0650 Warning lamp (MIL) control circuit
P0700 Transmission control system requests warning lamp
P0830 Clutch pedal switch A circuit
P0850 Park/neutral switch input circuit
U0001 High-speed CAN communication bus
U0073 Control module communication bus off
U0100 Lost communication with engine computer
U0101 Lost communication with transmission computer
U0121 Lost communication with ABS module
U0140 Lost communication with body control module
U0141 Lost communication with body control module A
U0155 Lost communication with instrument cluster
""")

LABELS = {"MITSUBISHI": "Mitsubishi manual (sister 4G9 engine)", "STANDARD": "Standard OBD-II",
          "UNVERIFIED": "Unverified third-party", "UNKNOWN": "Not in offline list"}

_SYSTEM = {"P": "Engine / powertrain", "C": "Chassis", "B": "Body", "U": "Network"}


def lookup(code: str) -> dict:
    code = code.strip().upper()
    std = STANDARD.get(code, "")
    if code in MITSUBISHI:
        text, tier = MITSUBISHI[code], "MITSUBISHI"
    elif code in STANDARD:
        text, tier = std, "STANDARD"
    elif code in UNVERIFIED:
        text, tier = UNVERIFIED[code], "UNVERIFIED"
    else:
        specific = len(code) == 5 and code[1] in "13"
        kind = "manufacturer-specific" if specific else "unlisted"
        text = f"{_SYSTEM.get(code[:1], 'Unknown')} {kind} code - check the service manual"
        tier = "UNKNOWN"
    also = std if tier == "MITSUBISHI" and std and std.lower() != text.lower() else ""
    return {"code": code, "text": text, "source": LABELS[tier], "also": also}


def search(query: str = "") -> list[dict]:
    q = query.strip().lower()
    codes = sorted(set(MITSUBISHI) | set(STANDARD) | set(UNVERIFIED))
    rows = [lookup(c) for c in codes]
    if q:
        rows = [r for r in rows if q in f"{r['code']} {r['text']} {r['also']}".lower()]
        if not rows and len(q) == 5:
            rows = [lookup(q)]
    return rows
