"""The note's text only exists in Python if Flet accepts it from the editor."""

from unittest.mock import MagicMock

import msgpack
from flet.controls.base_control import BaseControl
from flet.messaging.protocol import configure_encode_object_for_msgpack
from flet.messaging.session import Session
from flet_note_editor import NoteEditor


def test_flet_accepts_the_text_the_editor_sends():
    session = Session(MagicMock())
    # Sending the first page is what starts Flet's change tracking.
    msgpack.packb(
        session.get_page_patch(),
        default=configure_encode_object_for_msgpack(BaseControl),
    )
    editor = NoteEditor()
    session.page.add(editor)

    session.apply_patch(editor._i, {"title": "T", "value": '[{"insert": "a\\n"}]'})

    assert (editor.title, editor.value) == ("T", '[{"insert": "a\\n"}]')
