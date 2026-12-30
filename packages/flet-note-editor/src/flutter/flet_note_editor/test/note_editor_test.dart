import 'dart:convert';

import 'package:flet/flet.dart';
import 'package:flet_note_editor/src/note_editor.dart';
import 'package:material_ui/material_ui.dart';
import 'package:flutter/services.dart';
import 'package:flutter/material.dart' as sdk;
import 'package:flutter_quill/flutter_quill.dart';
import 'package:flutter_test/flutter_test.dart';

/// Stands in for the connection to Python and records what is sent to it.
class _FakeBackend implements FletBackend {
  late Control control;
  final values = <String>[];
  final events = <(String, Object?)>[];

  @override
  void updateControl(int id, Map<String, dynamic> props,
      {bool dart = true, bool python = true, bool notify = false}) {
    control.properties.addAll(props);
    if (props['value'] case final String value) values.add(value);
  }

  @override
  void triggerControlEvent(Control control, String eventName,
      [dynamic eventData]) {
    if (eventName == 'change') events.add((eventName, eventData));
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => null;
}

late _FakeBackend _backend;
int _nextId = 1;

Map<String, dynamic> _text(String text, [Map<String, dynamic>? attributes]) =>
    {'insert': text, if (attributes != null) 'attributes': attributes};

Map<String, dynamic> _table(String name, {int rows = 1}) => {
      'insert': {
        'ledger': jsonEncode({
          'date': '15/11/2026',
          'rows': [
            for (var i = 0; i < rows; i++)
              {'description': '$name $i', 'value': '1.000'},
          ],
        })
      }
    };

Future<QuillController> _open(WidgetTester tester, List<Object> delta) async {
  final backend = _backend = _FakeBackend();
  final id = _nextId++;
  backend.control = Control(
    id: id,
    type: 'NoteEditor',
    backend: backend,
    properties: {
      'value': jsonEncode(delta),
      'title': 'Nota',
      'on_change': true
    },
  );
  await tester.pumpWidget(MaterialApp(
    // The test font is wider than the real ones; keep the labels in bounds.
    builder: (context, child) => MediaQuery(
      data: MediaQuery.of(context)
          .copyWith(textScaler: const TextScaler.linear(0.6)),
      child: child!,
    ),
    home: Scaffold(
      body: NoteEditorControl(key: ValueKey(id), control: backend.control),
    ),
  ));
  return tester.widget<QuillEditor>(find.byType(QuillEditor)).controller;
}

/// Lets the cursor and history timers finish.
Future<void> _close(WidgetTester tester) async {
  await tester.pumpWidget(const SizedBox());
  await tester.pump(const Duration(seconds: 1));
}

/// The note as readable pieces: text, and `[name]` for each table.
String _shape(QuillController quill) => [
      for (final op in quill.document.toDelta().toList())
        op.data is String
            ? '${op.data}${op.attributes == null ? '' : '<${op.attributes!.values.join(',')}>'}'
            : '[${RegExp(r'(\w+) 0').firstMatch('${op.data}')!.group(1)}]'
    ].join();

Future<void> _copy(QuillController quill, int start, int end) async {
  quill.updateSelection(
      TextSelection(baseOffset: start, extentOffset: end), ChangeSource.local);
  quill.clipboardSelection(true);
}

Future<void> _paste(WidgetTester tester, QuillController quill, int start,
    [int? end]) async {
  quill.updateSelection(
      TextSelection(baseOffset: start, extentOffset: end ?? start),
      ChangeSource.local);
  await quill.clipboardPaste();
  await tester.pump(Duration.zero);
}

void main() {
  setUp(() {
    String? clipboard;
    TestWidgetsFlutterBinding.ensureInitialized()
        .defaultBinaryMessenger
        .setMockMethodCallHandler(SystemChannels.platform, (call) async {
      switch (call.method) {
        case 'Clipboard.setData':
          clipboard = (call.arguments as Map)['text'] as String?;
        case 'Clipboard.getData':
          return clipboard == null ? null : {'text': clipboard};
        case 'Clipboard.hasStrings':
          return {'value': clipboard != null};
      }
      return null;
    });
  });

  group('pasting a table copied from another note', () {
    /// Copies the table alone, then pastes it into a note made of [into].
    Future<QuillController> pasteInto(
        WidgetTester tester, List<Object> into, int start,
        [int? end]) async {
      final from =
          await _open(tester, [_text('a\n'), _table('T'), _text('\n')]);
      await _copy(from, 2, 3);
      final quill = await _open(tester, into);
      await _paste(tester, quill, start, end);
      return quill;
    }

    testWidgets('on an empty line', (tester) async {
      final quill = await pasteInto(tester, [_text('uno\n\ndos\n')], 4);
      expect(_shape(quill), 'uno\n[T]\ndos\n');
      expect(quill.selection.baseOffset, 6);
      await _close(tester);
    });

    testWidgets('inside a line splits it', (tester) async {
      final quill = await pasteInto(tester, [_text('uno dos\n')], 4);
      expect(_shape(quill), 'uno \n[T]\ndos\n');
      expect(quill.selection.baseOffset, 7);

      quill.undo();
      await tester.pump(Duration.zero);
      expect(_shape(quill), 'uno dos\n');
      await _close(tester);
    });

    testWidgets('at the start and at the end of a line', (tester) async {
      var quill = await pasteInto(tester, [_text('uno\ndos\n')], 4);
      expect(_shape(quill), 'uno\n[T]\ndos\n');
      quill = await pasteInto(tester, [_text('uno\ndos\n')], 3);
      expect(_shape(quill), 'uno\n[T]\ndos\n');
      await _close(tester);
    });

    testWidgets('at the end of the note leaves a line to write on',
        (tester) async {
      final quill = await pasteInto(tester, [_text('uno\n')], 3);
      expect(_shape(quill), 'uno\n[T]\n\n');
      expect(quill.selection.baseOffset, 6);
      await _close(tester);
    });

    testWidgets('into an empty note', (tester) async {
      final quill = await pasteInto(tester, [_text('\n')], 0);
      expect(_shape(quill), '[T]\n\n');
      await _close(tester);
    });

    testWidgets('twice keeps each one on its line', (tester) async {
      final quill = await pasteInto(tester, [_text('uno\n\ndos\n')], 4);
      await _paste(tester, quill, quill.selection.baseOffset);
      expect(_shape(quill), 'uno\n[T]\n[T]\ndos\n');
      await _close(tester);
    });

    testWidgets('over a selection replaces it', (tester) async {
      final quill = await pasteInto(tester, [_text('uno dos tres\n')], 4, 7);
      expect(_shape(quill), 'uno \n[T]\n tres\n');
      await _close(tester);
    });

    testWidgets('keeps the list around it and drops the empty item',
        (tester) async {
      const bullet = {'list': 'bullet'};
      var quill = await pasteInto(
          tester, [_text('pan'), _text('\n', bullet), _text('fin\n')], 1);
      expect(_shape(quill), 'p\n<bullet>[T]\nan\n<bullet>fin\n');

      quill = await pasteInto(
          tester, [_text('pan'), _text('\n\n', bullet), _text('fin\n')], 4);
      expect(_shape(quill), 'pan\n<bullet>[T]\nfin\n');
      await _close(tester);
    });

    testWidgets('with the text around it', (tester) async {
      final from = await _open(
          tester, [_text('antes\n'), _table('T'), _text('\ndespués\n')]);
      await _copy(from, 3, 11);
      final quill = await _open(tester, [_text('uno dos\n')]);
      await _paste(tester, quill, 4);
      expect(_shape(quill), 'uno es\n[T]\ndesdos\n');
      await _close(tester);
    });
  });

  testWidgets('one action is sent once, without repeating the note',
      (tester) async {
    final quill = await _open(tester, [_text('hola mundo\n')]);
    quill.replaceText(0, 4, 'adiós', const TextSelection.collapsed(offset: 5));
    quill.formatText(0, 5, Attribute.bold);
    quill.formatText(0, 5, Attribute.italic);
    await tester.pump(Duration.zero);

    expect(_backend.events, [('change', null)]);
    expect(_backend.values.single, contains('adiós'));
    expect(_backend.values.single, contains('italic'));
    await _close(tester);
  });

  testWidgets('an edit made just before closing is not lost', (tester) async {
    final quill = await _open(tester, [_text('hola\n')]);
    quill.replaceText(4, 0, '!', const TextSelection.collapsed(offset: 5));
    await tester.pumpWidget(const SizedBox());

    expect(_backend.values.single, contains('hola!'));
    await _close(tester);
  });

  testWidgets('typing or adding lines does not rebuild the tables',
      (tester) async {
    final quill = await _open(
        tester, [_text('uno\n'), _table('T', rows: 3), _text('\ndos\n')]);
    final cell = tester.element(find.text('T 1'));
    final widget = cell.widget;

    quill.replaceText(3, 0, 'x', const TextSelection.collapsed(offset: 4));
    await tester.pump(Duration.zero);
    expect(tester.element(find.text('T 1')).widget, same(widget));

    quill.replaceText(4, 0, '\n', const TextSelection.collapsed(offset: 5));
    await tester.pump(Duration.zero);
    expect(tester.element(find.text('T 1')), same(cell));
    expect(tester.takeException(), isNull);
    await _close(tester);
  });

  testWidgets('the format bar follows the caret and the history',
      (tester) async {
    final quill = await _open(tester, [
      _text('fuerte', {'bold': true}),
      _text(' normal\n'),
    ]);
    Color bold() =>
        tester.widget<Icon>(find.byIcon(Icons.format_bold_rounded)).color!;
    InkWell undo() => tester.widget<InkWell>(find.ancestor(
        of: find.text('Deshacer'), matching: find.byType(InkWell)));

    quill.updateSelection(
        const TextSelection.collapsed(offset: 10), ChangeSource.local);
    await tester.pump(Duration.zero);
    final off = bold();
    expect(undo().onTap, isNull);

    quill.updateSelection(
        const TextSelection.collapsed(offset: 3), ChangeSource.local);
    await tester.pump(Duration.zero);
    expect(bold(), isNot(off));

    quill.replaceText(3, 0, 'x', const TextSelection.collapsed(offset: 4));
    await tester.pump(Duration.zero);
    expect(undo().onTap, isNotNull);

    await tester.tap(find.text('Aa'));
    await tester.pumpAndSettle();
    expect(find.text('Subtítulo'), findsOneWidget);
    await _close(tester);
  });

  testWidgets('a table dragged by its handle still moves, more than once',
      (tester) async {
    final quill = await _open(
        tester, [_text('uno\n'), _table('T'), _text('\ndos\ntres\n')]);

    Future<void> dragTo(double Function(Rect editor) y) async {
      final handle = find.byIcon(Icons.drag_indicator_rounded);
      final gesture = await tester.startGesture(tester.getCenter(handle));
      final editor = tester.getRect(find.byType(QuillEditor));
      await gesture.moveBy(const Offset(0, 5));
      await tester.pump();
      await gesture.moveTo(Offset(editor.left + 60, y(editor)));
      await tester.pump();
      await gesture.up();
      await tester.pump(const Duration(milliseconds: 300));
    }

    await dragTo((editor) => editor.bottom - 2);
    expect(_shape(quill), 'uno\ndos\ntres\n[T]\n\n');
    await dragTo((editor) => editor.top + 2);
    expect(_shape(quill), '[T]\nuno\ndos\ntres\n\n');
    expect(tester.takeException(), isNull);
    await _close(tester);
  });

  group('the table sheet', () {
    Finder inSheet(Finder finder) =>
        find.descendant(of: find.byType(BottomSheet), matching: finder);

    Future<QuillController> openSheet(WidgetTester tester, int rows) async {
      final quill = await _open(
          tester, [_text('uno\n'), _table('T', rows: rows), _text('\n')]);
      // The line above moves the table after its widget was built.
      quill.replaceText(
          0, 0, 'cero\n', const TextSelection.collapsed(offset: 5));
      await tester.pump(Duration.zero);
      await tester.tap(find.text('Descripción'));
      await tester.pumpAndSettle();
      return quill;
    }

    testWidgets('adds up while typing and saves', (tester) async {
      final quill = await openSheet(tester, 2);
      expect(inSheet(find.text(r'$2.000')), findsOneWidget);

      await tester.enterText(inSheet(find.byType(TextField)).at(2), '5000');
      await tester.pump();
      expect(inSheet(find.text(r'$6.000')), findsOneWidget);

      await tester.tap(find.text('Listo'));
      await tester.pumpAndSettle();
      expect(find.text(r'$6.000'), findsOneWidget);
      expect(_backend.values.last, contains('5.000'));
      expect(_shape(quill), 'cero\nuno\n[T]\n');
      await _close(tester);
    });

    testWidgets('keeps its button above the system navigation bar',
        (tester) async {
      final view = tester.view;
      final ratio = view.devicePixelRatio;
      addTearDown(view.reset);
      view.padding = FakeViewPadding(bottom: 48 * ratio);
      view.viewPadding = FakeViewPadding(bottom: 48 * ratio);
      final screen = view.physicalSize.height / ratio;

      // A long table makes the sheet as tall as it gets.
      await openSheet(tester, 60);
      expect(tester.getBottomLeft(find.byType(FilledButton)).dy,
          lessThanOrEqualTo(screen - 48));

      // Over the keyboard there is no navigation bar to stay clear of.
      view.viewInsets = FakeViewPadding(bottom: 300 * ratio);
      view.padding = FakeViewPadding.zero;
      await tester.pumpAndSettle();
      final button = tester.getBottomLeft(find.byType(FilledButton)).dy;
      expect(button, lessThanOrEqualTo(screen - 300));
      expect(button, greaterThan(screen - 300 - 48));
      expect(tester.takeException(), isNull);

      await tester.tap(find.text('Listo'));
      await tester.pumpAndSettle();
      await _close(tester);
    });

    testWidgets('adds a row to a long table, ready to write', (tester) async {
      await openSheet(tester, 60);
      // Only the rows in view are built.
      expect(inSheet(find.byType(TextField)).evaluate().length, lessThan(60));

      await tester.scrollUntilVisible(inSheet(find.text('Agregar fila')), 400,
          scrollable: inSheet(find.byType(Scrollable)).first);
      await tester.ensureVisible(inSheet(find.text('Agregar fila')));
      await tester.pumpAndSettle();
      await tester.tap(inSheet(find.text('Agregar fila')));
      await tester.pumpAndSettle();
      tester.testTextInput.enterText('Nueva');
      await tester.pump();
      await tester.tap(find.text('Listo'));
      await tester.pumpAndSettle();

      final saved = jsonDecode(_backend.values.last) as List;
      final ledger = saved
          .map((op) => (op as Map)['insert'])
          .whereType<Map<String, dynamic>>()
          .single;
      final rows =
          (jsonDecode(ledger['ledger'] as String) as Map)['rows'] as List;
      expect(rows.length, 61);
      expect((rows.last as Map)['description'], 'Nueva');
      expect((rows.first as Map)['description'], 'T 0');
      await _close(tester);
    });

    testWidgets('removes the right row', (tester) async {
      await openSheet(tester, 3);
      await tester.tap(find.byTooltip('Quitar fila').at(1));
      await tester.pumpAndSettle();
      expect(inSheet(find.text(r'$2.000')), findsOneWidget);
      await tester.tap(find.text('Listo'));
      await tester.pumpAndSettle();
      expect(find.text('T 0'), findsOneWidget);
      expect(find.text('T 1'), findsNothing);
      expect(find.text('T 2'), findsOneWidget);
      await _close(tester);
    });
  });

  // flutter_quill draws with the SDK's Material, which a Flet app (material_ui)
  // does not provide.
  testWidgets('the copy menu draws, in the app colours', (tester) async {
    final quill = await _open(tester, [_text('hola mundo\n')]);
    await tester.tap(find.byType(QuillEditor));
    quill.updateSelection(
        const TextSelection(baseOffset: 0, extentOffset: 4),
        ChangeSource.local);
    await tester.pump();
    tester
        .state<QuillRawEditorState>(find.byType(QuillRawEditor))
        .showToolbar();
    await tester.pumpAndSettle();

    expect(tester.takeException(), isNull);
    expect(find.text('Copy'), findsOneWidget);
    final editor = tester.element(find.byType(QuillEditor));
    expect(sdk.Theme.of(editor).colorScheme.primary,
        Theme.of(editor).colorScheme.primary);
    await _close(tester);
  });
}
