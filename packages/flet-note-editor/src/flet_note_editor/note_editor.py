from dataclasses import dataclass
from typing import Annotated

import flet as ft


@dataclass
class NoteEditorHistoryEvent(ft.Event["NoteEditor"]):
    """Fired when undo/redo become (un)available."""

    can_undo: bool
    can_redo: bool


# Isolated: after each event Flet diffs from the nearest isolated ancestor.
# Without this that is the whole page, so every key pressed also walked the
# notes list that sits behind the editor.
@ft.control("NoteEditor", isolated=True)
class NoteEditor(ft.LayoutControl):
    """
    A title plus a rich text body (flutter_quill) with its own format bar.

    Formatting applies to the selection, or to the word under the caret when
    nothing is selected, like a word processor.
    """

    value: Annotated[str, ft.ClientPolicy.WRITABLE] = ""
    """Body as a Quill Delta, JSON-encoded. Kept in sync while typing."""

    title: Annotated[str, ft.ClientPolicy.WRITABLE] = ""
    """Title text. Kept in sync while typing."""

    header: ft.Control | None = None
    """Control shown above the title, scrolling with the note."""

    read_only: bool = False
    autofocus_title: bool = False
    title_hint: str = "Título"
    placeholder: str = "Escribe aquí…"

    text_color: ft.ColorValue | None = None
    muted_color: ft.ColorValue | None = None
    accent_color: ft.ColorValue | None = None
    accent_container_color: ft.ColorValue | None = None
    toolbar_color: ft.ColorValue | None = None
    divider_color: ft.ColorValue | None = None

    on_change: ft.ControlEventHandler[NoteEditor] | None = None
    """Fired on every edit; `title` and `value` are already up to date."""

    on_history_change: ft.EventHandler[NoteEditorHistoryEvent] | None = None

    async def undo(self):
        await self._invoke_method("undo")

    async def redo(self):
        await self._invoke_method("redo")

    async def focus(self):
        await self._invoke_method("focus")
