from typing import Protocol

from diezapp.features.notes.domain.models import Note


class NoteRepository(Protocol):
    def list(self) -> list[Note]: ...

    def get(self, note_id: str) -> Note | None:
        """One note, without reading the rest (the editor saves on every key)."""
        ...

    def replace_all(self, notes: list[Note]) -> None: ...

    def save(self, note: Note) -> None:
        """Write one existing note in place (the editor saves on every key)."""
        ...
