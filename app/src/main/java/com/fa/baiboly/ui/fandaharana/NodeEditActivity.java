package com.fa.baiboly.ui.fandaharana;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;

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
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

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

        Toolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        inputTitle = findViewById(R.id.inputTitle);
        form = findViewById(R.id.formContainer);

        inputTitle.setText(node.title == null ? "" : node.title);
        inputTitle.setHint(node.defaultTitle());

        setupHeader();
        if (node.isSeparator()) {
            findViewById(R.id.titleCard).setVisibility(View.GONE);
        } else {
            setupSuggestions();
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
    // En-tête du type
    // =========================================================

    private void setupHeader() {
        ImageView icon = findViewById(R.id.headerIcon);
        TextView type = findViewById(R.id.headerType);
        TextView desc = findViewById(R.id.headerDesc);
        icon.setImageResource(node.iconRes());
        type.setText(typeLabel());
        desc.setText(typeDescRes());
    }

    private String typeLabel() {
        switch (node.type) {
            case ProgramNode.TYPE_SECTION: return "Sampana";
            case ProgramNode.TYPE_TITLE: return "Lohateny";
            case ProgramNode.TYPE_HYMN: return "Hira";
            case ProgramNode.TYPE_BIBLE: {
                String cat = node.bibleCategoryTitle();
                return cat != null ? cat : "Vakiteny";
            }
            case ProgramNode.TYPE_PRAYER: return "Vavaka";
            case ProgramNode.TYPE_CREED: return "Fanekem-pinoana";
            case ProgramNode.TYPE_CHOIR: return "Antsan'ny Salema";
            case ProgramNode.TYPE_TEXT: return "Lahatsoratra";
            case ProgramNode.TYPE_OFFERING: return "Rakitra";
            case ProgramNode.TYPE_SEPARATOR: return "Fasaka";
            default: return "Hafa";
        }
    }

    private int typeDescRes() {
        switch (node.type) {
            case ProgramNode.TYPE_SECTION: return R.string.fd_node_desc_section;
            case ProgramNode.TYPE_TITLE: return R.string.fd_node_desc_title;
            case ProgramNode.TYPE_HYMN: return R.string.fd_node_desc_hymn;
            case ProgramNode.TYPE_BIBLE: return R.string.fd_node_desc_bible;
            case ProgramNode.TYPE_PRAYER: return R.string.fd_node_desc_prayer;
            case ProgramNode.TYPE_CREED: return R.string.fd_node_desc_creed;
            case ProgramNode.TYPE_CHOIR: return R.string.fd_node_desc_choir;
            case ProgramNode.TYPE_TEXT: return R.string.fd_node_desc_text;
            case ProgramNode.TYPE_OFFERING: return R.string.fd_node_desc_offering;
            case ProgramNode.TYPE_SEPARATOR: return R.string.fd_node_desc_separator;
            default: return R.string.fd_node_desc_custom;
        }
    }

    // =========================================================
    // Suggestions de titres (cas rares du même type)
    // =========================================================

    private void setupSuggestions() {
        View box = findViewById(R.id.suggestionsBox);
        final ChipGroup group = findViewById(R.id.chipGroupSuggestions);
        List<String> labels = new ArrayList<>();
        boolean inAsa = false;
        ProgramNode cur = node;
        while (cur != null) {
            String t = cur.title == null ? "" : cur.title.trim().toLowerCase();
            if (t.contains("asa vavolombelona")) { inAsa = true; break; }
            cur = findParent(root, cur.id);
        }
        String date = program.serviceDate != null && !program.serviceDate.isEmpty()
                ? program.serviceDate : TemplateCatalog.todayIso();
        boolean firstSunday = TemplateCatalog.isFirstSundayOfMonth(date);
        for (TemplateCatalog.Suggestion s : TemplateCatalog.rareSuggestions(inAsa, firstSunday)) {
            if (node.type.equals(s.type) && !labels.contains(s.label)) {
                labels.add(s.label);
            }
        }
        if (labels.isEmpty()) {
            box.setVisibility(View.GONE);
            return;
        }
        final String currentTitle = node.title == null ? "" : node.title.trim();
        LayoutInflater inf = getLayoutInflater();
        for (final String label : labels) {
            Chip chip = (Chip) inf.inflate(R.layout.item_node_suggestion_chip, group, false);
            chip.setText(label);
            chip.setChecked(label.equalsIgnoreCase(currentTitle));
            chip.setOnClickListener(v -> {
                inputTitle.setText(label);
                inputTitle.setSelection(label.length());
            });
            group.addView(chip);
        }
        inputTitle.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                String text = s == null ? "" : s.toString().trim();
                for (int i = 0; i < group.getChildCount(); i++) {
                    View child = group.getChildAt(i);
                    if (child instanceof Chip) {
                        Chip c = (Chip) child;
                        c.setChecked(text.equalsIgnoreCase(String.valueOf(c.getText())));
                    }
                }
            }
            @Override public void afterTextChanged(Editable s) {}
        });
    }

    // =========================================================
    // Formulaire selon le type
    // =========================================================

    private void buildForm() {
        form.removeAllViews();
        form.setTag(null);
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

    /** Carte arrondie d'une section du formulaire. */
    private LinearLayout addSection() {
        MaterialCardView card = new MaterialCardView(this);
        card.setCardElevation(0f);
        card.setRadius(dp(18));
        card.setStrokeWidth(dp(1));
        card.setStrokeColor(ContextCompat.getColor(this, R.color.card_stroke));
        card.setCardBackgroundColor(MaterialColors.getColor(this,
                com.google.android.material.R.attr.colorSurface,
                ContextCompat.getColor(this, R.color.window_bg)));
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        content.setPadding(pad, pad, pad, pad);
        card.addView(content);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(14);
        form.addView(card, lp);
        return content;
    }

    private TextView fieldLabel(int textRes) {
        TextView tv = new TextView(this);
        tv.setText(textRes);
        tv.setAllCaps(true);
        tv.setTextSize(12f);
        tv.setLetterSpacing(0.06f);
        tv.setTextColor(MaterialColors.getColor(this,
                androidx.appcompat.R.attr.colorPrimary,
                ContextCompat.getColor(this, R.color.lit_icon_tint)));
        return tv;
    }

    private EditText addTextField(LinearLayout parent, int hintRes, int minLines, boolean multiline) {
        TextInputLayout til = new TextInputLayout(this);
        til.setHint(getString(hintRes));
        int r = dp(14);
        til.setBoxCornerRadii(r, r, r, r);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        parent.addView(til, lp);

        TextInputEditText et = new TextInputEditText(til.getContext());
        et.setTextSize(15f);
        et.setMinLines(minLines);
        et.setGravity(Gravity.TOP | Gravity.START);
        if (multiline) {
            et.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        } else {
            et.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        }
        til.addView(et);
        return et;
    }

    private Chip addChoiceChip(ChipGroup group, String label) {
        Chip chip = (Chip) getLayoutInflater()
                .inflate(R.layout.item_node_choice_chip, group, false);
        chip.setText(label);
        group.addView(chip);
        return chip;
    }

    private int onSurfaceVariant() {
        return MaterialColors.getColor(this,
                com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF4B5563);
    }

    private int onSurface() {
        return MaterialColors.getColor(this,
                com.google.android.material.R.attr.colorOnSurface, 0xFF1F2937);
    }

    private void buildBibleForm() {
        final List<ProgramNode.BibleRef> refs = new ArrayList<>(node.bibleRefs());
        LinearLayout section = addSection();
        section.addView(fieldLabel(R.string.fd_node_refs));

        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        boxLp.topMargin = dp(6);
        section.addView(box, boxLp);

        final Runnable render = new Runnable() {
            @Override
            public void run() {
                box.removeAllViews();
                if (refs.isEmpty()) {
                    TextView empty = new TextView(NodeEditActivity.this);
                    empty.setText(R.string.fd_no_reading);
                    empty.setTextSize(14f);
                    empty.setTextColor(onSurfaceVariant());
                    empty.setPadding(0, dp(6), 0, dp(2));
                    box.addView(empty);
                    return;
                }
                for (int i = 0; i < refs.size(); i++) {
                    final int index = i;
                    MaterialCardView row = new MaterialCardView(NodeEditActivity.this);
                    row.setCardElevation(0f);
                    row.setRadius(dp(12));
                    row.setStrokeWidth(0);
                    row.setCardBackgroundColor(MaterialColors.getColor(NodeEditActivity.this,
                            com.google.android.material.R.attr.colorSurfaceVariant,
                            ContextCompat.getColor(NodeEditActivity.this, R.color.chip_bg)));
                    LinearLayout content = new LinearLayout(NodeEditActivity.this);
                    content.setOrientation(LinearLayout.HORIZONTAL);
                    content.setGravity(Gravity.CENTER_VERTICAL);
                    content.setPadding(dp(12), dp(4), dp(4), dp(4));
                    row.addView(content);

                    TextView tv = new TextView(NodeEditActivity.this);
                    tv.setText(refs.get(i).display());
                    tv.setTextSize(15f);
                    tv.setTextColor(onSurface());
                    content.addView(tv, new LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                    ImageButton del = new ImageButton(NodeEditActivity.this);
                    del.setImageResource(R.drawable.ic_delete);
                    del.setBackgroundResource(android.R.color.transparent);
                    del.setImageTintList(ColorStateList.valueOf(
                            ContextCompat.getColor(NodeEditActivity.this, R.color.danger)));
                    del.setContentDescription(getString(R.string.fd_delete_node));
                    del.setOnClickListener(v -> {
                        refs.remove(index);
                        node.payload = NodePayloadParser.biblePayload(refs);
                        run();
                    });
                    int size = dp(40);
                    content.addView(del, new LinearLayout.LayoutParams(size, size));

                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT);
                    rlp.topMargin = dp(6);
                    box.addView(row, rlp);
                }
            }
        };
        render.run();

        MaterialButton add = new MaterialButton(this);
        add.setText(R.string.fd_pick_reading);
        add.setAllCaps(false);
        add.setCornerRadius(dp(14));
        add.setIconResource(R.drawable.ic_add);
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

        MaterialButton restore = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        restore.setText(R.string.fd_restore_perikopa);
        restore.setAllCaps(false);
        restore.setCornerRadius(dp(14));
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
        buttons.addView(add, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        rlp.setMarginStart(dp(8));
        buttons.addView(restore, rlp);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(12);
        section.addView(buttons, blp);
    }

    private void buildHymnForm() {
        LinearLayout section = addSection();
        section.addView(fieldLabel(R.string.lit_add_hymn));

        final TextView current = new TextView(this);
        current.setTextSize(16f);
        current.setTextColor(onSurface());
        current.setText(hymnLabel());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(8);
        section.addView(current, clp);

        MaterialButton pick = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        pick.setText(R.string.fd_pick_song);
        pick.setAllCaps(false);
        pick.setCornerRadius(dp(14));
        pick.setIconResource(R.drawable.ic_music_note);
        pick.setOnClickListener(v -> new SongPickerSheet(song -> {
            node.payload = NodePayloadParser.hymnPayload(song.getCategory(),
                    song.getNumber(), new ArrayList<>(), song.getTitle());
            if (node.title == null || node.title.trim().isEmpty()) {
                node.title = song.getTitle();
                inputTitle.setText(node.title == null ? "" : node.title);
            }
            current.setText(hymnLabel());
        }, node.hymnBook(), node.hymnNumber())
                .show(getSupportFragmentManager(), "node_song_picker"));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(12);
        section.addView(pick, plp);
    }

    private String hymnLabel() {
        String book = node.hymnBook();
        Integer number = node.hymnNumber();
        if (number == null) return "Tsy mbola misy hira — " + getString(R.string.fd_pick_song);
        String label = com.fa.baiboly.data.litorjia.ReferenceResolver
                .displaySongBook(book) + " " + number;
        if (!node.hymnLabel().isEmpty()) label += " · " + node.hymnLabel();
        return label;
    }

    private void buildPrayerForm() {
        LinearLayout section = addSection();
        section.addView(fieldLabel(R.string.fd_node_kind));

        final String[] kinds = NodePayloadParser.prayerKinds();
        final ChipGroup group = new ChipGroup(this);
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        glp.topMargin = dp(8);
        section.addView(group, glp);

        String cur = node.prayerKind();
        int sel = kinds.length; // « Hafa » par défaut
        final List<Chip> chips = new ArrayList<>();
        for (int i = 0; i <= kinds.length; i++) {
            String label = i < kinds.length
                    ? NodePayloadParser.prayerKindLabel(kinds[i]) : "Hafa";
            if (i < kinds.length && kinds[i].equals(cur)) sel = i;
            chips.add(addChoiceChip(group, label));
        }
        if (sel >= 0 && sel < chips.size()) chips.get(sel).setChecked(true);

        final EditText note = addTextField(section, R.string.fd_node_note, 2, true);
        note.setText(node.note());

        form.setTag((Runnable) () -> {
            int checked = group.getCheckedChipId();
            int idx = -1;
            for (int i = 0; i < chips.size(); i++) {
                if (chips.get(i).getId() == checked) { idx = i; break; }
            }
            String kind = idx >= 0 && idx < kinds.length ? kinds[idx] : null;
            node.payload = NodePayloadParser.prayerPayload(kind,
                    trimOrNull(note.getText().toString()));
        });
    }

    private void buildCreedForm() {
        LinearLayout section = addSection();
        section.addView(fieldLabel(R.string.fd_node_version));

        final ChipGroup group = new ChipGroup(this);
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        glp.topMargin = dp(8);
        section.addView(group, glp);

        Integer cur = node.creedVersion();
        int sel = Math.max(0, Math.min(3, (cur == null ? 1 : cur) - 1));
        final List<Chip> chips = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            chips.add(addChoiceChip(group, "Fanekem-pinoana v" + i));
        }
        chips.get(sel).setChecked(true);

        form.setTag((Runnable) () -> {
            int checked = group.getCheckedChipId();
            int idx = 0;
            for (int i = 0; i < chips.size(); i++) {
                if (chips.get(i).getId() == checked) { idx = i; break; }
            }
            node.payload = NodePayloadParser.creedPayload(idx + 1);
        });
    }

    private void buildBodyForm() {
        LinearLayout section = addSection();
        final EditText body = addTextField(section, R.string.fd_node_body, 5, true);
        body.setText(node.displayText());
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
