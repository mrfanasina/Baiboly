package com.fa.baiboly.ui.fandaharana;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fa.baiboly.R;
import com.fa.baiboly.data.ColorManager;
import com.fa.baiboly.data.litorjia.LitorjiaJsonService;
import com.fa.baiboly.data.litorjia.LitorjiaRepository;
import com.fa.baiboly.data.litorjia.NodePayloadParser;
import com.fa.baiboly.data.litorjia.PerikopaFiller;
import com.fa.baiboly.data.litorjia.Program;
import com.fa.baiboly.data.litorjia.ProgramNode;
import com.fa.baiboly.data.litorjia.ReferenceResolver;
import com.fa.baiboly.data.litorjia.TemplateCatalog;
import com.fa.baiboly.databinding.ActivityProgramCulteBinding;
import com.fa.baiboly.ui.reader.ProgramSession;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Détail d'un programme de culte (Fianakaviana / Litorjia I–IV) en cartes :
 * glisser-déposer, clic -> écran d'édition plein écran, mode riche
 * (séparateurs, chants, textes…), image de fond.
 */
public class ProgramCulteActivity extends AppCompatActivity {

    private static final int UNDO_LIMIT = 20;

    private ActivityProgramCulteBinding binding;
    private LitorjiaRepository repo;
    private Program program;
    private ProgramNode root;
    // Mode édition activé par défaut ; on peut le verrouiller ensuite.
    private boolean editMode = true;
    private boolean richMode = false;
    private int dragTouchSlop = 24;
    private boolean dragArranging = false;
    private CulteCardAdapter adapter;
    private ItemTouchHelper touchHelper;
    private android.view.Menu toolbarMenu;

    private final List<String> undoStack = new ArrayList<>();
    private final List<Flat> flat = new ArrayList<>();

    private ActivityResultLauncher<String> pickBackground;

    public static Intent intent(Context ctx, String programId) {
        Intent i = new Intent(ctx, ProgramCulteActivity.class);
        i.putExtra("programId", programId);
        return i;
    }

    public static void open(Context ctx, String programId) {
        ctx.startActivity(intent(ctx, programId));
    }

    static final class Flat {
        final ProgramNode node;
        final int depth;
        /** Vrai pour la ligne « + » à la fin d'un groupe d'enfants. */
        final boolean addRow;
        Flat(ProgramNode node, int depth) { this(node, depth, false); }
        Flat(ProgramNode node, int depth, boolean addRow) {
            this.node = node; this.depth = depth; this.addRow = addRow;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ColorManager.applyGlobalTheme(this);
        super.onCreate(savedInstanceState);
        binding = ActivityProgramCulteBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        repo = new LitorjiaRepository(this);
        String id = getIntent().getStringExtra("programId");
        program = repo.getProgram(id);
        if (program == null || program.root == null) {
            Toast.makeText(this, R.string.fd_create_failed, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        root = program.root;
        richMode = program.richMode;
        ensureFirstReadingTitle();

        setSupportActionBar(binding.toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowTitleEnabled(false);
        }
        binding.toolbar.setNavigationOnClickListener(v -> finish());
        syncModeSwitch();

        dragTouchSlop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        binding.recyclerCards.setLayoutManager(new LinearLayoutManager(this));
        adapter = new CulteCardAdapter();
        binding.recyclerCards.setAdapter(adapter);
        setupDragAndDrop();

        binding.btnRead.setOnClickListener(v -> readAll());
        binding.btnEmptyAdd.setOnClickListener(v -> {
            if (!editMode) toggleEditMode();
            showAddMenu(root);
        });

        pickBackground = registerForActivityResult(
                new ActivityResultContracts.GetContent(), uri -> {
                    if (uri != null) saveBackground(uri);
                });

        applyBackground();
        refreshHeader();
        adapter.notifyDataSetChanged();
    }

    /**
     * Pour Fianakaviana et les Litorjia : la toute première lecture s'appelle
     * « Fitarihana » par défaut (au lieu de « Vakiteny »).
     */
    private void ensureFirstReadingTitle() {
        String tpl = program.templateId;
        if (tpl == null) return;
        if (!"fianakaviana".equals(tpl) && !tpl.startsWith("litorjia")) return;
        ProgramNode first = firstBible(root);
        if (first == null || (first.title != null && !first.title.trim().isEmpty())) return;
        first.title = "Fitarihana";
        saveNow();
    }

    private ProgramNode firstBible(ProgramNode parent) {
        for (ProgramNode c : parent.children) {
            if (ProgramNode.TYPE_BIBLE.equals(c.type)) return c;
            ProgramNode deep = firstBible(c);
            if (deep != null) return deep;
        }
        return null;
    }

    private void syncModeSwitch() {
        binding.switchSimple.setOnCheckedChangeListener(null);
        binding.switchSimple.setChecked(!richMode);
        binding.switchSimple.setOnCheckedChangeListener((btn, checked) -> {
            boolean simple = checked;
            if (richMode == !simple) return;
            richMode = !simple;
            program.richMode = richMode;
            repo.setRichMode(program.id, richMode);
            rebuild();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Retour de l'écran d'édition : recharger l'arbre depuis la base.
        String id = getIntent().getStringExtra("programId");
        Program fresh = repo.getProgram(id);
        if (fresh != null && fresh.root != null) {
            program = fresh;
            root = fresh.root;
            richMode = fresh.richMode;
            syncModeSwitch();
            applyBackground();
            refreshHeader();
            rebuild();
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_program_culte, menu);
        toolbarMenu = menu;
        updateMenuState();
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return onMenuItem(item) || super.onOptionsItemSelected(item);
    }

    // =========================================================
    // En-tête + liste aplatie
    // =========================================================

    private void refreshHeader() {
        binding.textTitle.setText(program.title == null ? "" : program.title);
        List<ProgramNode> all = new ArrayList<>();
        program.root = root;
        program.flatten(all);
        all.remove(root);
        int incomplete = 0;
        int visible = 0;
        for (ProgramNode n : all) {
            if (n.hidden) continue;
            visible++;
            if (n.isIncomplete()) incomplete++;
        }
        StringBuilder meta = new StringBuilder();
        if (program.serviceDate != null && !program.serviceDate.isEmpty()) {
            meta.append(program.serviceDate).append(" · ");
        }
        String tpl = repo.templateLabel(program.templateId);
        meta.append(tpl == null ? "—" : tpl);
        meta.append(" · ").append(getString(R.string.fd_item_count, visible));
        meta.append(" · ").append(getString(richMode ? R.string.fd_rich_hint
                : R.string.fd_simple_hint));
        binding.textMeta.setText(meta.toString());

        if (incomplete > 0) {
            binding.badgeTodo.setVisibility(View.VISIBLE);
            binding.badgeTodo.setText(getString(R.string.fd_todo_count, incomplete));
        } else {
            binding.badgeTodo.setVisibility(View.GONE);
        }
        updateMenuState();
    }

    private void rebuild() {
        flat.clear();
        collect(root, 0);
        adapter.notifyDataSetChanged();
        boolean anyNode = false;
        for (Flat f : flat) {
            if (!f.addRow) { anyNode = true; break; }
        }
        boolean empty = !anyNode;
        binding.emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        binding.recyclerCards.setVisibility(empty ? View.GONE : View.VISIBLE);
        List<ProgramSession.Item> readable = new ArrayList<>();
        collectReadable(root, readable);
        // Le bouton Vakio reste affiché même en mode édition.
        int readVis = readable.isEmpty() ? View.GONE : View.VISIBLE;
        binding.btnRead.setVisibility(readVis);
        binding.readBar.setVisibility(readVis);
        refreshHeader();
    }

    // =========================================================
    // Lecture : session avec tous les éléments lisibles
    // =========================================================

    private void readAll() {
        List<ProgramSession.Item> session = new ArrayList<>();
        collectReadable(root, session);
        if (session.isEmpty()) {
            Toast.makeText(this, R.string.fd_no_reading, Toast.LENGTH_SHORT).show();
            return;
        }
        ProgramSession.openReader(this, ProgramSession.encode(session), 0);
    }

    private void collectReadable(ProgramNode parent, List<ProgramSession.Item> out) {
        for (ProgramNode n : parent.children) {
            if (n.hidden) continue;
            collectNodeReadable(n, out);
            collectReadable(n, out);
        }
    }

    /** Ajoute les items lisibles d'un seul noeud (pas de récursion). */
    private void collectNodeReadable(ProgramNode n, List<ProgramSession.Item> out) {
        // Un élément vide (à remplir) n'est pas lu.
        if (n.isIncomplete()) return;
        if (ProgramNode.TYPE_BIBLE.equals(n.type)) {
            for (ProgramNode.BibleRef r : n.bibleRefs()) {
                String ref = r.display();
                if (ref == null || ref.trim().isEmpty()) continue;
                if (r.book == null || r.book.trim().isEmpty()) continue;
                if (r.chapter == null || r.chapter.trim().isEmpty()) continue;
                String label = r.label != null && !r.label.isEmpty()
                        ? r.label : n.displayTitle();
                out.add(new ProgramSession.Item("verse", ref.trim(), label));
            }
        } else if (ProgramNode.TYPE_HYMN.equals(n.type)) {
            ReferenceResolver.SongInfo info = new ReferenceResolver(this)
                    .findSong(n.hymnBook(), n.hymnNumber());
            if (info != null) {
                String title = n.hymnLabel();
                if (title == null || title.trim().isEmpty()) {
                    title = info.title != null && !info.title.isEmpty()
                            ? info.title : info.id;
                }
                out.add(new ProgramSession.Item("song", info.id, title));
            }
        } else if (ProgramNode.TYPE_CREED.equals(n.type)) {
            Integer v = n.creedVersion();
            if (v == null || v < 1 || v > 4) v = 1;
            out.add(new ProgramSession.Item("fanekena", "V" + v,
                    n.displayTitle()));
        }
    }

    /** Vrai si le nœud est (ou est dans) une section « Asa vavolombelona ». */
    private boolean isInsideAsaVavolombelona(ProgramNode target) {
        ProgramNode cur = target;
        while (cur != null) {
            String title = cur.title == null ? "" : cur.title.trim().toLowerCase();
            if (title.contains("asa vavolombelona")) return true;
            cur = findParent(root, cur.id);
        }
        return false;
    }

    /** Carte vide : toast non bloquant puis choix direct (chant ou vakiteny). */
    private void fillNode(ProgramNode target) {
        if (ProgramNode.TYPE_HYMN.equals(target.type)) {
            Toast.makeText(this, R.string.fd_fill_hymn,
                    Toast.LENGTH_SHORT).show();
            new SongPickerSheet(song -> {
                pushUndoState();
                target.payload = NodePayloadParser.hymnPayload(song.getCategory(),
                        song.getNumber(), target.hymnStanzas(), song.getTitle());
                if (target.title == null || target.title.trim().isEmpty()
                        || target.title.equalsIgnoreCase("hira")) {
                    target.title = song.getTitle();
                }
                saveNow();
                rebuild();
            }, target.hymnBook(), target.hymnNumber())
                    .show(getSupportFragmentManager(), "fill_song_picker");
            return;
        }
        if (ProgramNode.TYPE_BIBLE.equals(target.type)) {
            Toast.makeText(this, R.string.fd_fill_bible,
                    Toast.LENGTH_SHORT).show();
            new BiblePickerSheet((reference, title) -> {
                pushUndoState();
                List<ProgramNode.BibleRef> parsed = PerikopaFiller.parse(reference,
                        new ReferenceResolver(this));
                if (parsed.isEmpty()) {
                    ProgramNode.BibleRef raw = new ProgramNode.BibleRef();
                    raw.book = reference;
                    parsed.add(raw);
                }
                target.payload = NodePayloadParser.biblePayload(parsed);
                saveNow();
                rebuild();
            }).show(getSupportFragmentManager(), "fill_bible_picker");
            return;
        }
        // Autres types incomplets : ouverture de l'écran d'édition.
        NodeEditActivity.open(this, program.id, target.id);
    }

    /** Mode simple : clic sur une carte -> lecture directe de cet élément. */
    private void openNodeRead(ProgramNode target) {
        if (target.isIncomplete()) {
            fillNode(target);
            return;
        }
        List<ProgramSession.Item> session = new ArrayList<>();
        int anchor = -1;
        for (Flat f : flat) {
            int before = session.size();
            collectNodeReadable(f.node, session);
            if (f.node == target && anchor < 0 && session.size() > before) {
                anchor = before;
            }
        }
        if (session.isEmpty()) {
            Toast.makeText(this, R.string.fd_no_reading, Toast.LENGTH_SHORT).show();
            return;
        }
        if (anchor < 0) {
            // Carte vide (non encore remplie) : on ne lit pas.
            Toast.makeText(this, R.string.fd_nothing_to_read, Toast.LENGTH_SHORT).show();
            return;
        }
        int runStart = ProgramSession.runStart(session, anchor);
        ProgramSession.openReader(this, ProgramSession.encode(session),
                runStart, anchor - runStart);
    }

    /** Types que l'application sait ouvrir directement dans un lecteur. */
    private static boolean isReadableType(String type) {
        return ProgramNode.TYPE_BIBLE.equals(type)
                || ProgramNode.TYPE_HYMN.equals(type)
                || ProgramNode.TYPE_CREED.equals(type);
    }

    private void collect(ProgramNode parent, int depth) {
        if (richMode) {
            // Mode complet : arbre hiérarchique tel quel.
            for (ProgramNode n : parent.children) {
                if (n.hidden) continue;
                flat.add(new Flat(n, depth));
                collect(n, depth + 1);
            }
            // En mode édition : bouton « + » à la fin de chaque groupe d'enfants
            // pour ajouter au même niveau (y compris tout en bas, au niveau racine).
            if (editMode && (parent == root || hasVisibleChild(parent))) {
                flat.add(new Flat(parent, depth, true));
            }
            return;
        }
        // Mode simple : seulement les éléments lisibles (vakiteny, hira,
        // fanekem-pinoana), à plat, sans hiérarchie ni titres.
        for (ProgramNode n : parent.children) {
            if (n.hidden) continue;
            if (isReadableType(n.type) && !n.isIncomplete()) {
                flat.add(new Flat(n, 0));
            }
            collect(n, 0);
        }
    }

    private boolean hasVisibleChild(ProgramNode n) {
        for (ProgramNode c : n.children) {
            if (!c.hidden) return true;
        }
        return false;
    }

    private boolean rootHasVisibleChild() {
        return hasVisibleChild(root);
    }

    private void updateMenuState() {
        if (toolbarMenu == null) return;
        MenuItem add = toolbarMenu.findItem(R.id.menu_add);
        if (add != null) {
            add.setVisible(editMode || !rootHasVisibleChild());
        }
        MenuItem edit = toolbarMenu.findItem(R.id.menu_edit_toggle);
        if (edit != null) {
            edit.setTitle(editMode ? R.string.fd_menu_read : R.string.fd_menu_edit);
            edit.setIcon(editMode ? R.drawable.ic_lock_open : R.drawable.ic_lock);
        }
        MenuItem clearBg = toolbarMenu.findItem(R.id.menu_clear_bg);
        if (clearBg != null) {
            clearBg.setVisible(program.background != null && !program.background.isEmpty());
        }
    }

    private void toggleEditMode() {
        editMode = !editMode;
        adapter.notifyDataSetChanged();
        rebuild();
    }

    // =========================================================
    // Autosave / undo
    // =========================================================

    private void pushUndoState() {
        program.root = root;
        undoStack.add(LitorjiaJsonService.export(program));
        while (undoStack.size() > UNDO_LIMIT) undoStack.remove(0);
    }

    private void saveNow() {
        program.root = root;
        repo.saveTree(program, root);
        refreshHeader();
    }

    private void undoLast() {
        if (undoStack.isEmpty()) {
            Toast.makeText(this, R.string.lit_nothing_to_undo, Toast.LENGTH_SHORT).show();
            return;
        }
        String snapshot = undoStack.remove(undoStack.size() - 1);
        LitorjiaJsonService.Report r = LitorjiaJsonService.parse(snapshot, repo);
        if (r.ok && r.root != null) {
            r.root.id = root.id;
            root = r.root;
            program.root = root;
            repo.saveTree(program, root);
            rebuild();
        }
    }

    // =========================================================
    // Menu
    // =========================================================

    private boolean onMenuItem(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.menu_add) {
            if (!editMode) toggleEditMode();
            showAddMenu(root);
            return true;
        }
        if (id == R.id.menu_edit_toggle) {
            toggleEditMode();
            return true;
        }
        if (id == R.id.menu_background) {
            pickBackground.launch("image/*");
            return true;
        }
        if (id == R.id.menu_clear_bg) {
            program.background = null;
            repo.setBackground(program.id, null);
            applyBackground();
            updateMenuState();
            return true;
        }
        if (id == R.id.menu_undo) {
            undoLast();
            return true;
        }
        if (id == R.id.menu_restore_perikopa) {
            pushUndoState();
            PerikopaFiller.fillReadings(root, this, program, () -> {
                saveNow();
                rebuild();
            });
            return true;
        }
        if (id == R.id.menu_rename) {
            showRename();
            return true;
        }
        if (id == R.id.menu_export) {
            copyJson();
            return true;
        }
        if (id == R.id.menu_delete) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.fd_delete_title)
                    .setMessage(R.string.fd_delete_msg)
                    .setPositiveButton(R.string.common_eny, (d, w) -> {
                        repo.deleteProgram(program.id);
                        finish();
                    })
                    .setNegativeButton(R.string.common_tsia, null)
                    .show();
            return true;
        }
        return false;
    }

    private void showRename() {
        View v = LayoutInflater.from(this).inflate(R.layout.dialog_create_program, null);
        EditText input = v.findViewById(R.id.inputName);
        input.setText(program.title);
        TextView title = v.findViewById(R.id.dialogTitle);
        title.setText(R.string.fd_menu_rename);
        AlertDialog dialog = new AlertDialog.Builder(this).create();
        dialog.setView(v);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        v.findViewById(R.id.btnCancel).setOnClickListener(x -> dialog.dismiss());
        v.findViewById(R.id.btnConfirm).setOnClickListener(x -> {
            String name = input.getText().toString().trim();
            if (!name.isEmpty()) {
                repo.renameProgram(program.id, name, null);
                program.title = name;
                root.title = name;
                refreshHeader();
            }
            dialog.dismiss();
        });
        dialog.show();
    }

    private void copyJson() {
        program.root = root;
        String json = LitorjiaJsonService.export(program);
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("fandaharana", json));
        Toast.makeText(this, R.string.lit_copied, Toast.LENGTH_SHORT).show();
    }

    // =========================================================
    // Image de fond
    // =========================================================

    private void saveBackground(Uri uri) {
        try {
            File out = new File(getFilesDir(), "fd_bg_" + program.id.replaceAll("[^A-Za-z0-9]", "_") + ".img");
            try (InputStream in = getContentResolver().openInputStream(uri);
                 FileOutputStream fos = new FileOutputStream(out)) {
                if (in == null) throw new Exception("stream");
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) fos.write(buf, 0, n);
            }
            program.background = out.getAbsolutePath();
            repo.setBackground(program.id, program.background);
            applyBackground();
            updateMenuState();
        } catch (Exception e) {
            Toast.makeText(this, R.string.fd_bg_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void applyBackground() {
        if (program.background == null || program.background.isEmpty()) {
            binding.bgImage.setImageDrawable(null);
            binding.bgImage.setVisibility(View.GONE);
            binding.bgScrim.setVisibility(View.GONE);
            return;
        }
        Bitmap bmp = BitmapFactory.decodeFile(program.background);
        if (bmp == null) {
            binding.bgImage.setImageDrawable(null);
            binding.bgImage.setVisibility(View.GONE);
            binding.bgScrim.setVisibility(View.GONE);
            return;
        }
        binding.bgImage.setImageBitmap(bmp);
        binding.bgImage.setVisibility(View.VISIBLE);
        binding.bgScrim.setVisibility(View.VISIBLE);
    }

    // =========================================================
    // Ajout d'élément (types + suggestions cas rares)
    // =========================================================

    private void showAddMenu(ProgramNode parent) {
        final ProgramNode target = parent == null ? root : parent;
        final String[] labels = {
                getString(R.string.lit_add_section),
                getString(R.string.lit_add_title),
                getString(R.string.lit_add_hymn),
                getString(R.string.lit_add_bible),
                getString(R.string.lit_add_prayer),
                getString(R.string.lit_add_creed),
                getString(R.string.lit_add_choir),
                getString(R.string.lit_add_text),
                getString(R.string.lit_add_offering),
                getString(R.string.lit_add_custom),
                "Fasaka (séparateur)"};
        final String[] types = {
                ProgramNode.TYPE_SECTION, ProgramNode.TYPE_TITLE, ProgramNode.TYPE_HYMN,
                ProgramNode.TYPE_BIBLE, ProgramNode.TYPE_PRAYER, ProgramNode.TYPE_CREED,
                ProgramNode.TYPE_CHOIR, ProgramNode.TYPE_TEXT, ProgramNode.TYPE_OFFERING,
                ProgramNode.TYPE_CUSTOM, ProgramNode.TYPE_SEPARATOR};
        final boolean inAsa = isInsideAsaVavolombelona(target);
        final String date = program.serviceDate != null && !program.serviceDate.isEmpty()
                ? program.serviceDate : TemplateCatalog.todayIso();
        final boolean firstSunday = TemplateCatalog.isFirstSundayOfMonth(date);
        final List<TemplateCatalog.Suggestion> suggestions =
                TemplateCatalog.rareSuggestions(inAsa, firstSunday);
        List<String> all = new ArrayList<>();
        for (String l : labels) all.add(l);
        all.add(getString(R.string.fd_suggestions));
        for (TemplateCatalog.Suggestion s : suggestions) all.add("  · " + s.label);
        new AlertDialog.Builder(this)
                .setTitle(R.string.fd_add_element)
                .setItems(all.toArray(new String[0]), (d, which) -> {
                    if (which < 0) return;
                    if (which < types.length) {
                        addNode(types[which], null, target);
                    } else if (which == types.length) {
                        // En-tête de la section suggestions : rien à ajouter
                    } else {
                        int idx = which - types.length - 1;
                        if (idx >= 0 && idx < suggestions.size()) {
                            TemplateCatalog.Suggestion s = suggestions.get(idx);
                            addNode(s.type, s.label, target);
                        }
                    }
                })
                .show();
    }

    private void addNode(String type, String presetTitle, ProgramNode parent) {
        if (!editMode) toggleEditMode();
        final ProgramNode target = parent == null ? root : parent;
        // Chant : le sélecteur de chant s'ouvre directement, sans écran
        // d'édition. Le titre par défaut est la catégorie (sokajy) du chant.
        if (ProgramNode.TYPE_HYMN.equals(type)) {
            new SongPickerSheet(song -> {
                ProgramNode n = appendNode(ProgramNode.TYPE_HYMN, song.getTitle(), target);
                n.payload = NodePayloadParser.hymnPayload(song.getCategory(),
                        song.getNumber(), new ArrayList<>(), song.getTitle());
                saveNow();
                rebuild();
            }).show(getSupportFragmentManager(), "culte_song_picker");
            return;
        }
        // Lecture : le sélecteur Bible s'ouvre directement, sans écran
        // d'édition. Pas de titre pour l'instant (la catégorie du livre
        // sert de titre par défaut à l'affichage).
        if (ProgramNode.TYPE_BIBLE.equals(type)) {
            new BiblePickerSheet((reference, title) -> {
                List<ProgramNode.BibleRef> parsed = PerikopaFiller.parse(reference,
                        new ReferenceResolver(this));
                if (parsed.isEmpty()) {
                    ProgramNode.BibleRef raw = new ProgramNode.BibleRef();
                    raw.book = reference;
                    parsed.add(raw);
                }
                ProgramNode n = appendNode(ProgramNode.TYPE_BIBLE, null, target);
                n.payload = NodePayloadParser.biblePayload(parsed);
                saveNow();
                rebuild();
            }).show(getSupportFragmentManager(), "culte_bible_picker");
            return;
        }
        ProgramNode n = appendNode(type, presetTitle, target);
        if (ProgramNode.TYPE_PRAYER.equals(type)) {
            n.payload = NodePayloadParser.prayerPayload(null, null);
        } else if (ProgramNode.TYPE_CREED.equals(type)) {
            n.payload = NodePayloadParser.creedPayload(
                    TemplateCatalog.defaultCreedVersion(program.templateId));
        } else if (ProgramNode.TYPE_TEXT.equals(type) || ProgramNode.TYPE_CHOIR.equals(type)
                || ProgramNode.TYPE_OFFERING.equals(type) || ProgramNode.TYPE_CUSTOM.equals(type)) {
            n.payload = NodePayloadParser.bodyPayload("");
        }
        saveNow();
        rebuild();
        NodeEditActivity.open(this, program.id, n.id);
    }

    /** Ajoute un nouveau noeud à la fin des enfants de {@code target}. */
    private ProgramNode appendNode(String type, String presetTitle, ProgramNode target) {
        pushUndoState();
        ProgramNode n = new ProgramNode();
        n.id = UUID.randomUUID().toString();
        n.parentId = target.id;
        n.position = target.children.size();
        n.type = type;
        n.origin = ProgramNode.ORIGIN_MANUAL;
        n.title = presetTitle;
        n.expanded = true;
        target.children.add(n);
        target.expanded = true;
        return n;
    }

    // =========================================================
    // Drag & drop des cartes (mode édition)
    // =========================================================

    private void setupDragAndDrop() {
        ItemTouchHelper.Callback callback = new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            @Override
            public int getMovementFlags(@NonNull RecyclerView rv,
                                        @NonNull RecyclerView.ViewHolder vh) {
                int pos = posOf(vh);
                if (pos < 0 || pos >= flat.size() || flat.get(pos).addRow) {
                    return makeMovementFlags(0, 0);
                }
                // Toujours autorisé ; le mode tsotra utilise ce même comportement.
                return makeMovementFlags(
                        ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
            }

            @Override
            public boolean onMove(@NonNull RecyclerView rv,
                                  @NonNull RecyclerView.ViewHolder viewHolder,
                                  @NonNull RecyclerView.ViewHolder target) {
                int fromPos = posOf(viewHolder);
                int toPos = posOf(target);
                if (fromPos == RecyclerView.NO_POSITION || toPos == RecyclerView.NO_POSITION
                        || fromPos >= flat.size() || toPos >= flat.size()) return false;
                if (flat.get(fromPos).addRow || flat.get(toPos).addRow) return false;
                ProgramNode from = flat.get(fromPos).node;
                ProgramNode to = flat.get(toPos).node;
                boolean after = toPos > fromPos;
                boolean pushed = false;
                if (!dragArranging) {
                    pushUndoState();
                    pushed = true;
                }
                if (!reorderNextTo(from, to, after)) {
                    if (pushed) undoStack.remove(undoStack.size() - 1);
                    return false;
                }
                // Déplacement visuel immédiat : on retire la carte source et
                // on l'insère à côté de la cible.
                if (!after && fromPos < toPos) toPos--;
                Flat moved = flat.remove(fromPos);
                int dest = Math.max(0, Math.min(toPos, flat.size()));
                flat.add(dest, moved);
                dragArranging = true;
                adapter.notifyItemMoved(fromPos, dest);
                return true;
            }

            @Override
            public void clearView(@NonNull RecyclerView rv,
                                  @NonNull RecyclerView.ViewHolder viewHolder) {
                super.clearView(rv, viewHolder);
                if (dragArranging) {
                    dragArranging = false;
                    rv.post(() -> {
                        saveNow();
                        rebuild();
                    });
                }
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {}

            @Override
            public boolean isLongPressDragEnabled() { return false; }
        };
        touchHelper = new ItemTouchHelper(callback);
        touchHelper.attachToRecyclerView(binding.recyclerCards);
    }

    private static int posOf(RecyclerView.ViewHolder vh) {
        int p = vh.getBindingAdapterPosition();
        if (p == RecyclerView.NO_POSITION) p = vh.getLayoutPosition();
        return p;
    }

    private ProgramNode parentOf(ProgramNode n) {
        ProgramNode p = findParent(root, n.id);
        return p == null ? root : p;
    }

    private ProgramNode findParent(ProgramNode cur, String id) {
        for (ProgramNode c : cur.children) {
            if (c.id.equals(id)) return cur;
            ProgramNode deep = findParent(c, id);
            if (deep != null) return deep;
        }
        return null;
    }

    private boolean isAncestor(ProgramNode ancestor, ProgramNode node) {
        for (ProgramNode c : ancestor.children) {
            if (c == node || isAncestor(c, node)) return true;
        }
        return false;
    }

    /** Place {@code from} juste avant / après {@code to}, dans la branche de celui-ci. */
    private boolean reorderNextTo(ProgramNode from, ProgramNode to, boolean after) {
        if (from == null || to == null || from == to) return false;
        if (isAncestor(from, to)) return false;
        ProgramNode fromParent = parentOf(from);
        int fi = fromParent.children.indexOf(from);
        if (fi < 0) return false;
        fromParent.children.remove(fi);
        ProgramNode toParent = parentOf(to);
        int ti = toParent.children.indexOf(to);
        if (ti < 0) ti = toParent.children.size();
        toParent.children.add(after ? ti + 1 : ti, from);
        from.parentId = toParent.id;
        return true;
    }

    private void confirmDelete(ProgramNode n) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.lit_delete_node_title)
                .setMessage(R.string.fd_delete_node_msg)
                .setPositiveButton(R.string.common_eny, (d, w) -> {
                    pushUndoState();
                    ProgramNode parent = parentOf(n);
                    parent.children.remove(n);
                    saveNow();
                    rebuild();
                })
                .setNegativeButton(R.string.common_tsia, null)
                .show();
    }

    // =========================================================
    // Adapter des cartes
    // =========================================================

    class CulteCardAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

        private static final int VIEW_NODE = 0;
        private static final int VIEW_ADD = 1;

        @Override
        public int getItemViewType(int position) {
            return flat.get(position).addRow ? VIEW_ADD : VIEW_NODE;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inf = LayoutInflater.from(parent.getContext());
            if (viewType == VIEW_ADD) {
                return new AddVH(inf.inflate(R.layout.item_cult_add, parent, false));
            }
            return new VH(inf.inflate(R.layout.item_cult_node, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            Flat fn = flat.get(position);
            if (fn.addRow) {
                AddVH ah = (AddVH) holder;
                int indent = Math.min(fn.depth, 4) * 12;
                ViewGroup.MarginLayoutParams lp =
                        (ViewGroup.MarginLayoutParams) ah.itemView.getLayoutParams();
                lp.setMarginStart(dp(12 + indent));
                ah.itemView.setLayoutParams(lp);
                final ProgramNode parentNode = fn.node;
                ah.btnAdd.setOnClickListener(v -> showAddMenu(parentNode));
                return;
            }
            VH h = (VH) holder;
            ProgramNode n = fn.node;

            // Mode simple : liste à plat, sans indentation hiérarchique.
            int indent = richMode ? Math.min(fn.depth, 4) * 12 : 0;
            ViewGroup.MarginLayoutParams lp =
                    (ViewGroup.MarginLayoutParams) h.card.getLayoutParams();
            lp.setMarginStart(dp(12 + indent));
            h.card.setLayoutParams(lp);

            String titleText = n.displayTitle();
            String typeText = typeLabel(n);
            h.textTitle.setText(titleText);
            h.textType.setText(typeText);
            h.textType.setVisibility(typeText.equalsIgnoreCase(titleText)
                    ? View.GONE : View.VISIBLE);
            h.icon.setImageResource(n.iconRes());
            int color = ContextCompat.getColor(h.itemView.getContext(),
                    colorResOf(n.type));
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(color);
            h.iconBg.setBackground(circle);

            // Résumé / texte : en mode riche (ou édition) les textes s'affichent.
            StringBuilder sub = new StringBuilder();
            if (n.isSeparator()) {
                sub.append("——————");
            } else if (richMode || editMode) {
                String summary = n.summary();
                if (summary != null && !summary.isEmpty()) sub.append(summary);
                String text = n.displayText();
                if (!text.isEmpty() && !text.equals(summary)) {
                    if (sub.length() > 0) sub.append("\n");
                    sub.append(text);
                }
            } else {
                String summary = n.summary();
                if (summary != null) sub.append(summary);
            }
            if (sub.length() > 0) {
                h.textSummary.setText(sub.toString());
                h.textSummary.setVisibility(View.VISIBLE);
            } else {
                h.textSummary.setVisibility(View.GONE);
            }

            h.badgeTodo.setVisibility(n.isIncomplete() ? View.VISIBLE : View.GONE);
            h.badgeTodo.setText(R.string.fd_hamenoana);

            // Contrôles d'édition masqués en mode simple.
            h.dragHandle.setVisibility(richMode ? View.VISIBLE : View.GONE);
            h.btnDelete.setVisibility(richMode ? View.VISIBLE : View.GONE);
            h.btnDelete.setOnClickListener(v -> confirmDelete(n));
            // Bouton « + » dans le parent : ajouter un enfant (mode édition).
            h.btnAddChild.setVisibility(richMode && editMode ? View.VISIBLE : View.GONE);
            h.btnAddChild.setOnClickListener(v -> {
                if (!editMode) toggleEditMode();
                showAddMenu(n);
            });
            h.dragHandle.setOnTouchListener((v, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN
                        && touchHelper != null) {
                    touchHelper.startDrag(h);
                    return true;
                }
                return false;
            });

            // Glisser-déposer depuis toute la carte : on démarre le drag dès
            // que le doigt se déplace au-delà du seuil tactile.
            h.card.setOnTouchListener((v, event) -> {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        h.downX = event.getRawX();
                        h.downY = event.getRawY();
                        h.startingDrag = false;
                        return false;
                    case MotionEvent.ACTION_MOVE:
                        if (!h.startingDrag
                                && Math.hypot(event.getRawX() - h.downX,
                                        event.getRawY() - h.downY) > dragTouchSlop) {
                            h.startingDrag = true;
                            if (touchHelper != null) {
                                touchHelper.startDrag(h);
                                return true;
                            }
                        }
                        return h.startingDrag;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        boolean wasDragging = h.startingDrag;
                        h.startingDrag = false;
                        return wasDragging;
                    default:
                        return false;
                }
            });

            // Chants, lectures et fanekem-pinoana : clic = ouverture directe
            // dans le lecteur (appui long = modification).
            // Autres types : clic = édition en mode complet.
            h.card.setOnClickListener(v -> {
                if (isReadableType(n.type)) {
                    openNodeRead(n);
                } else if (richMode || editMode) {
                    NodeEditActivity.open(ProgramCulteActivity.this, program.id, n.id);
                } else {
                    openNodeRead(n);
                }
            });
            h.card.setOnLongClickListener(v -> {
                NodeEditActivity.open(ProgramCulteActivity.this, program.id, n.id);
                return true;
            });
        }

        @Override
        public int getItemCount() { return flat.size(); }

        class VH extends RecyclerView.ViewHolder {
            com.google.android.material.card.MaterialCardView card;
            View iconBg;
            ImageView icon, dragHandle, btnDelete, btnAddChild;
            TextView textTitle, textType, textSummary, badgeTodo;
            float downX, downY;
            boolean startingDrag;

            VH(@NonNull View v) {
                super(v);
                card = (com.google.android.material.card.MaterialCardView) v;
                iconBg = v.findViewById(R.id.typeIconBg);
                icon = v.findViewById(R.id.typeIcon);
                dragHandle = v.findViewById(R.id.dragHandle);
                btnDelete = v.findViewById(R.id.btnDelete);
                btnAddChild = v.findViewById(R.id.btnAddChild);
                textTitle = v.findViewById(R.id.textTitle);
                textType = v.findViewById(R.id.textType);
                textSummary = v.findViewById(R.id.textSummary);
                badgeTodo = v.findViewById(R.id.badgeTodo);
            }
        }

        class AddVH extends RecyclerView.ViewHolder {
            com.google.android.material.button.MaterialButton btnAdd;

            AddVH(@NonNull View v) {
                super(v);
                btnAdd = v.findViewById(R.id.btnAddSibling);
            }
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private String typeLabel(ProgramNode n) {
        switch (n.type) {
            case ProgramNode.TYPE_SECTION: return "Sampana";
            case ProgramNode.TYPE_TITLE: return "Lohateny";
            case ProgramNode.TYPE_HYMN: return "Hira";
            case ProgramNode.TYPE_BIBLE: {
                String cat = n.bibleCategoryTitle();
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

    private int colorResOf(String type) {
        switch (type) {
            case ProgramNode.TYPE_BIBLE: return R.color.type_verse;
            case ProgramNode.TYPE_HYMN:
            case ProgramNode.TYPE_CHOIR: return R.color.type_song;
            case ProgramNode.TYPE_CREED: return R.color.type_fanekena;
            case ProgramNode.TYPE_PRAYER: return R.color.type_prayer;
            case ProgramNode.TYPE_TEXT: return R.color.type_text;
            case ProgramNode.TYPE_SECTION: return R.color.program_color_purple;
            case ProgramNode.TYPE_TITLE: return R.color.program_color_blue;
            case ProgramNode.TYPE_OFFERING: return R.color.program_color_green;
            case ProgramNode.TYPE_SEPARATOR: return R.color.program_color_slate;
            default: return R.color.program_color_orange;
        }
    }
}
