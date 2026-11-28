"""ECU read/write framework.

IMPORTANT: this ships NO working kernel for the ML Triton 4G64 ECU. Reading/writing flash needs
(a) the exact ECU part number / MCU, (b) its diagnostic protocol, (c) its bootloader/seed-key or a
flash kernel. None of these are publicly confirmed for this ECU, so they must be established on your
car (see docs/RESEARCH.md). A kernel is a class implementing `FlashKernel`; SafeFlasher wraps it
with backups, size/checksum checks and confirmation so a bad write cannot go out unguarded.
"""
from __future__ import annotations

import os
import time
from abc import ABC, abstractmethod
from typing import Callable

from .rom import Rom


class FlashError(Exception):
    pass


class FlashKernel(ABC):
    ecu_ids: tuple[str, ...] = ()   # ECU/cal IDs this kernel is validated for
    rom_size: int = 0

    @abstractmethod
    def identify(self) -> str: ...
    @abstractmethod
    def read_rom(self, progress: Callable[[int, int], None]) -> bytes: ...
    @abstractmethod
    def write_rom(self, data: bytes, progress: Callable[[int, int], None]) -> None: ...


class SafeFlasher:
    def __init__(self, kernel: FlashKernel, backup_dir: str = "backups",
                 battery_v: Callable[[], float | None] | None = None, min_volts: float = 12.4):
        self.k, self.dir, self.battery_v, self.min_volts = kernel, backup_dir, battery_v, min_volts
        os.makedirs(backup_dir, exist_ok=True)

    def read(self, progress=lambda a, b: None) -> Rom:
        ident = self.k.identify()
        data = self.k.read_rom(progress)
        if self.k.rom_size and len(data) != self.k.rom_size:
            raise FlashError(f"read {len(data)} bytes, expected {self.k.rom_size}")
        rom = Rom(data, ident)
        path = os.path.join(self.dir, f"{ident}_{time.strftime('%Y%m%d_%H%M%S')}_stock.bin")
        rom.save(path)
        return rom

    def write(self, rom: Rom, confirm: str, progress=lambda a, b: None):
        ident = self.k.identify()
        if confirm != "I-HAVE-A-VERIFIED-STOCK-BACKUP":
            raise FlashError("write refused: pass the confirmation phrase")
        if self.k.ecu_ids and ident not in self.k.ecu_ids:
            raise FlashError(f"kernel not validated for ECU {ident}")
        if self.k.rom_size and len(rom.data) != self.k.rom_size:
            raise FlashError("ROM size mismatch")
        if self.battery_v:
            v = self.battery_v()
            if v is None or v < self.min_volts:
                raise FlashError(f"battery {v} V too low; connect a charger (>= {self.min_volts} V)")
        stock = self.read(progress)  # fresh backup immediately before writing
        if stock.sha256() == rom.sha256():
            raise FlashError("ROM identical to what is already in the ECU")
        self.k.write_rom(bytes(rom.data), progress)
        if self.k.read_rom(progress) != bytes(rom.data):
            raise FlashError("VERIFY FAILED - re-flash the backup immediately, do not turn the key off")
