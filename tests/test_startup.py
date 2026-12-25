import asyncio
import subprocess
import sys
from pathlib import Path

import pytest

from diezapp.bootstrap.lifecycle import run_google_drive_scheduler

SRC = Path(__file__).parent.parent / "src"


def test_startup_does_not_load_the_network_stack():
    # Only Google Drive needs these, and they are slow to import on a phone.
    code = (
        "import sys, diezapp.bootstrap.app, diezapp.bootstrap.composition;"
        "print([m for m in ('httpx', 'truststore', 'fpdf') if m in sys.modules])"
    )
    result = subprocess.run(
        [sys.executable, "-c", code],
        cwd=SRC,
        capture_output=True,
        text=True,
        check=True,
    )

    assert result.stdout.strip() == "[]"


def test_a_due_backup_waits_for_the_app_to_open():
    steps = []

    class Scheduler:
        def is_due(self):
            return True

        def seconds_until_due(self):
            return 60

    class Backup:
        async def run(self, refresh):
            steps.append("backup")

    class Token:
        execute = None

    async def sleep(seconds):
        steps.append("sleep")
        if len(steps) >= 3:
            raise asyncio.CancelledError

    with pytest.raises(asyncio.CancelledError):
        asyncio.run(run_google_drive_scheduler(Scheduler(), Backup(), Token(), sleep))

    assert steps == ["sleep", "backup", "sleep"]
