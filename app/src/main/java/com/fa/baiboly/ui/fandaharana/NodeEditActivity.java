package com.fa.baiboly.ui.fandaharana;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.fa.baiboly.R;
import com.fa.baiboly.data.ColorManager;
import com.fa.baiboly.data.litorjia.LitorjiaRepository;
import com.fa.baiboly.data.litorjia.NodePayloadParser;
import com.fa.baiboly.data.litorjia.PerikopaFiller;
import com.fa.baiboly.data.litorjia.Program;
import com.fa.baiboly.data.litorjia.ProgramNode;
import com.fa.baiboly.data.litorjia.ReferenceResolver;
import com.fa.baiboly.data.litorjia.TemplateCatalog;
import com.fa.baiboly.data.perikopa.PerikopaService;
import com.fa.baiboly.models.PerikopaDay;
import com.fa.baiboly.ui.reader.ProgramSession;

import java.util.ArrayList;
import java.util.List;

/**
 * Écran d'édition d'un élément d'un programme de culte (plein écran, pas un
 * pop-up). Enregistre dans la base au retour.
 */
public class NodeEditActivity extends AppCompatActivity {

    private LitorjiaRepository repo;
    private Program program;
    private ProgramNode node;
    private ProgramNode root;

    private EditText inputTitle;
    private LinearLayout form;

    public static Intent intent(Context ctx, String programId, String nodeId) {
        Intent i = new Intent(ctx, NodeEditActivity.class);
        i.putExtra("programId", programId);
        i.putExtra("nodeId", nodeId);
        return i;
    }

    public static void open(Context ctx, String programId, String nodeId) {
        ctx.startActivity(intent(ctx, programId, nodeId));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ColorManager.applyGlobalTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_node_edit);
        repo = new LitorjiaRepository(this);
        program = repo.getProgram(getIntent().getStringExtra("programId"));
        if (program == null || program.root == null) { finish(); return; }
        root = program.root;
        String nodeId = getIntent().getStringExtra("nodeId");
        node = find(root, nodeId);
        if (node == null) { finish(); return; }

        findViewById(R.id.toolbar).setOnClickListener(v -> finish());
        inputTitle = findViewById(R.id.inputTitle);
        form = findViewById(R.id.formContainer);

        inputTitle.setText(node.title == null ? "" : node.title);
        inputTitle.setHint(node.defaultTitle());
        if (node.isSeparator()) {
            findViewById(R.id.titleLayout).setVisibility(View.GONE);
        }

        buildForm();

        findViewById(R.id.btnSave).setOnClickListener(v -> save());
        findViewById(R.id.btnDelete).setOnClickListener(v -> confirmDelete());
        findViewById(R.id.btnRead).setOnClickListener(v -> read());
    }

    private ProgramNode find(ProgramNode cur, String id) {
        if (id == null) return null;
        for (ProgramNode c : cur.children) {
            if (id.equals(c.id)) return c;
            ProgramNode deep = find(c, id);
            if (deep != null) return deep;
        }
        return null;
    }

    private ProgramNode findParent(ProgramNode cur, String id) {
        for (ProgramNode c : cur.children) {
            if (c.id.equals(id)) return cur;
            ProgramNode deep = findParent(c, id);
            if (deep != null) return deep;
        }
        return null;
    }

    // =========================================================
    // Formulaire selon le type
    // =========================================================

    private void buildForm() {
        form.removeAllViews();
        switch (node.type) {
            case ProgramNode.TYPE_BIBLE:
                buildBibleForm();
                break;
            case ProgramNode.TYPE_HYMN:
                buildHymnForm();
                break;
            case ProgramNode.TYPE_PRAYER:
                buildPrayerForm();
                break;
            case ProgramNode.TYPE_CREED:
                buildCreedForm();
                break;
            case ProgramNode.TYPE_TEXT:
            case ProgramNode.TYPE_CHOIR:
            case ProgramNode.TYPE_OFFERING:
            case ProgramNode.TYPE_CUSTOM:
                buildBodyForm();
                break;
            default:
                // section, title, separator : titre seulement
                break;
        }
    }

    private void buildBibleForm() {
        final List<ProgramNode.BibleRef> refs = new ArrayList<>(node.bibleRefs());
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        form.addView(box);

        final Runnable render = new Runnable() {
            @Override
            public void run() {
                box.removeAllViews();
                if (refs.isEmpty()) {
                    TextView empty = new TextView(NodeEditActivity.this);
                    empty.setText(R.string.fd_no_reading);
                    empty.setTextSize(14f);
                    empty.setPadding(0, dp(6), 0, dp(10));
                    box.addView(empty);
                    return;
                }
                for (int i = 0; i < refs.size(); i++) {
                    final int index = i;
                    LinearLayout row = new LinearLayout(NodeEditActivity.this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                    TextView tv = new TextView(NodeEditActivity.this);
                    tv.setText(refs.get(i).display());
                    tv.setTextSize(16f);
                    row.addView(tv, new LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                    ImageButton del = new ImageButton(NodeEditActivity.this);
                    del.setImageResource(R.drawable.ic_delete);
                    del.setBackgroundResource(android.R.color.transparent);
                    del.setOnClickListener(v -> {
                        refs.remove(index);
                        run();
                    });
                    int size = dp(40);
                    row.addView(del, new LinearLayout.LayoutParams(size, size));
                    box.addView(row);
                }
            }
        };
        render.run();

        com.google.android.material.button.MaterialButton add =
                new com.google.android.material.button.MaterialButton(this);
        add.setText(R.string.fd_pick_reading);
        add.setAllCaps(false);
        add.setOnClickListener(v -> new BiblePickerSheet((reference, title) -> {
            List<ProgramNode.BibleRef> parsed = PerikopaFiller.parse(reference,
                    new ReferenceResolver(NodeEditActivity.this));
            if (parsed.isEmpty()) {
                ProgramNode.BibleRef raw = new ProgramNode.BibleRef();
                raw.book = reference;
                raw.label = title;
                refs.add(raw);
            } else {
                for (ProgramNode.BibleRef r : parsed) {
                    if (r.label == null || r.label.isEmpty()) r.label = title;
                }
                refs.addAll(parsed);
            }
            node.payload = NodePayloadParser.biblePayload(refs);
            render.run();
        }).show(getSupportFragmentManager(), "node_bible_picker"));

        com.google.android.material.button.MaterialButton restore =
                new com.google.android.material.button.MaterialButton(this,
                        null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        restore.setText(R.string.fd_restore_perikopa);
        restore.setAllCaps(false);
        restore.setOnClickListener(v -> {
            PerikopaDay day = new PerikopaService(this).getPerikopaByDate(program.serviceDate);
            if (day == null || day.getVerses() == null || day.getVerses().isEmpty()) {
                Toast.makeText(this, R.string.lit_no_perikopa, Toast.LENGTH_SHORT).show();
                return;
            }
            refs.clear();
            ReferenceResolver resolver = new ReferenceResolver(this);
            for (String s : day.getVerses()) {
                if (s == null || s.trim().isEmpty()) continue;
                refs.addAll(PerikopaFiller.parse(s, resolver));
            }
            node.payload = NodePayloadParser.biblePayload(refs);
            render.run();
        });

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setPadding(0, dp(10), 0, 0);
        buttons.addView(add, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        rlp.setMarginStart(dp(8));
        buttons.addView(restore, rlp);
        form.addView(buttons);
    }

    private void buildHymnForm() {
        final TextView current = new TextView(this);
        current.setTextSize(16f);
        current.setText(hymnLabel());
        form.addView(current);

        com.google.android.material.button.MaterialButton pick =
                new com.google.android.material.button.MaterialButton(this);
        pick.setText(R.string.fd_pick_song);
        pick.setAllCaps(false);
        pick.setOnClickListener(v -> new SongPickerSheet(song -> {
            node.payload = NodePayloadParser.hymnPayload(song.getCategory(),
                    song.getNumber(), new ArrayList<>(), song.getTitle());
            if (node.title == null || node.title.trim().isEmpty()) node.title = song.getTitle();
            inputTitle.setText(node.title == null ? "" : node.title);
            current.setText(hymnLabel());
            form.getChildAt(0).invalidate();
            buildForm();
        }, node.hymnBook(), node.hymnNumber())
                .show(getSupportFragmentManager(), "node_song_picker"));
        form.addView(pick, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    private String hymnLabel() {
        String book = node.hymnBook();
        Integer number = node.hymnNumber();
        if (number == null) return "Tsy mbola misy hira — " + getString(R.string.fd_pick_song);
        String label = (book == null ? "" : book) + " " + number;
        if (!node.hymnLabel().isEmpty()) label += " · " + node.hymnLabel();
        return label;
    }

    private void buildPrayerForm() {
        final String[] kinds = NodePayloadParser.prayerKinds();
        List<String> labels = new ArrayList<>();
        for (String k : kinds) labels.add(NodePayloadParser.prayerKindLabel(k));
        labels.add("Hafa");

        TextView l = new TextView(this);
        l.setText(R.string.fd_node_kind);
        form.addView(l);
        final Spinner sp = new Spinner(this);
        sp.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, labels));
        int sel = labels.size() - 1;
        String cur = node.prayerKind();
        for (int i = 0; i < kinds.length; i++) {
            if (kinds[i].equals(cur)) { sel = i; break; }
        }
        sp.setSelection(sel);
        form.addView(sp);

        TextView ln = new TextView(this);
        ln.setText(R.string.fd_node_note);
        ln.setPadding(0, dp(10), 0, 0);
        form.addView(ln);
        final EditText note = new EditText(this);
        note.setTextSize(15f);
        note.setMinLines(2);
        note.setText(node.note());
        form.addView(note);

        form.setTag(new Runnable() {
            @Override
            public void run() {
                int pos = sp.getSelectedItemPosition();
                String kind = pos >= 0 && pos < kinds.length ? kinds[pos] : null;
                node.payload = NodePayloadParser.prayerPayload(kind,
                        trimOrNull(note.getText().toString()));
            }
        });
    }

    private void buildCreedForm() {
        TextView l = new TextView(this);
        l.setText(R.string.fd_node_version);
        form.addView(l);
        final Spinner sp = new Spinner(this);
        List<String> labels = new ArrayList<>();
        for (int i = 1; i <= 4; i++) labels.add("Fanekem-pinoana v" + i);
        sp.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, labels));
        Integer cur = node.creedVersion();
        sp.setSelection(Math.max(0, Math.min(3, (cur == null ? 1 : cur) - 1)));
        form.addView(sp);
        form.setTag((Runnable) () -> {
            node.payload = NodePayloadParser.creedPayload(sp.getSelectedItemPosition() + 1);
        });
    }

    private void buildBodyForm() {
        TextView l = new TextView(this);
        l.setText(R.string.fd_node_body);
        form.addView(l);
        final EditText body = new EditText(this);
        body.setTextSize(15f);
        body.setMinLines(4);
        body.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        body.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        body.setText(node.displayText());
        form.addView(body);
        form.setTag((Runnable) () -> node.payload =
                NodePayloadParser.bodyPayload(trimOrNull(body.getText().toString())));
    }

    private String trimOrNull(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    // =========================================================
    // Enregistrement / suppression / lecture
    // =========================================================

    private void save() {
        if (!node.isSeparator()) {
            node.title = inputTitle.getText().toString().trim();
        }
        Object tag = form.getTag();
        if (tag instanceof Runnable) ((Runnable) tag).run();
        program.root = root;
        repo.saveTree(program, root);
        Toast.makeText(this, R.string.fd_saved, Toast.LENGTH_SHORT).show();
        setResult(RESULT_OK);
        finish();
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.lit_delete_node_title)
                .setMessage(R.string.fd_delete_node_msg)
                .setPositiveButton(R.string.common_eny, (d, w) -> {
                    ProgramNode parent = findParent(root, node.id);
                    if (parent != null) parent.children.remove(node);
                    program.root = root;
                    repo.saveTree(program, root);
                    setResult(RESULT_OK);
                    finish();
                })
                .setNegativeButton(R.string.common_tsia, null)
                .show();
    }

    /** Ouvre l'élément dans le lecteur existant (Bible / chant). */
    private void read() {
        if (ProgramNode.TYPE_BIBLE.equals(node.type)) {
            List<ProgramNode.BibleRef> refs = node.bibleRefs();
            if (refs.isEmpty()) {
                Toast.makeText(this, R.string.fd_no_reading, Toast.LENGTH_SHORT).show();
                return;
            }
            List<ProgramSession.Item> items = new ArrayList<>();
            for (ProgramNode.BibleRef r : refs) {
                String ref = r.display();
                if (ref.trim().isEmpty()) continue;
                items.add(new ProgramSession.Item("verse", ref,
                        r.label != null && !r.label.isEmpty() ? r.label : ref));
            }
            if (items.isEmpty()) {
                Toast.makeText(this, R.string.fd_no_reading, Toast.LENGTH_SHORT).show();
                return;
            }
            startActivity(new Intent(this, com.fa.baiboly.ui.verses.VersesActivity.class)
                    .putExtra("reading", items.get(0).reference));
            return;
        }
        if (ProgramNode.TYPE_HYMN.equals(node.type)) {
            ReferenceResolver.SongInfo info = new ReferenceResolver(this)
                    .findSong(node.hymnBook(), node.hymnNumber());
            if (info == null) {
                Toast.makeText(this, R.string.song_detail_hira_tsy_hita,
                        Toast.LENGTH_SHORT).show();
                return;
            }
            ProgramSession.openSingle(this, info.id, "song");
            return;
        }
        Toast.makeText(this, R.string.fd_read, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
