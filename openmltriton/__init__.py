"""OpenMLTriton - offline diagnostics and ROM tools for the Mitsubishi ML Triton."""
import os as _os
import sys as _sys

__version__ = "0.2.0"

# pyserial ships in ./vendor so running from source never needs a download.
_vendor = _os.path.join(_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__))), "vendor")
if _os.path.isdir(_vendor) and _vendor not in _sys.path:
    _sys.path.insert(0, _vendor)
