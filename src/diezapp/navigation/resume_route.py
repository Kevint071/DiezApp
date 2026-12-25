"""Remember the screen to return to if Android drops the app behind a picker.

The system file picker is another app. While it is in front, Android may destroy
ours to free memory; coming back then starts it from scratch, on "Inicio". The
route is kept in the database, so the new start can go back to where it was.
"""

import time
from collections.abc import Callable, Iterator
from contextlib import contextmanager

_KEY = "resume_route"
# Past this, opening the app is a new visit rather than a return from a picker.
MAX_AGE_SECONDS = 15 * 60


class ResumeRoute:
    def __init__(
        self,
        get_setting: Callable[[str], str | None],
        set_setting: Callable[[str, str], None],
        now: Callable[[], float] = time.time,
    ):
        self._get = get_setting
        self._set = set_setting
        self._now = now

    @contextmanager
    def hold(self, route: str) -> Iterator[None]:
        """Keep ``route`` stored for as long as the picker is open."""
        self._set(_KEY, f"{self._now()}|{route}")
        yield
        # Not in a `finally`: when only the screen is destroyed, Flet ends the
        # picker call with an error just before the new start reads the route.
        self._set(_KEY, "")

    def take(self) -> str | None:
        """Return the route to go back to, if any, and forget it."""
        stored = self._get(_KEY)
        if not stored:
            return None
        self._set(_KEY, "")
        saved_at, _, route = stored.partition("|")
        try:
            age = self._now() - float(saved_at)
        except ValueError:
            return None
        return route if 0 <= age <= MAX_AGE_SECONDS else None
