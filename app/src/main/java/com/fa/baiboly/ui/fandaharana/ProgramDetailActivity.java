package com.fa.baiboly.ui.fandaharana;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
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

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.SearchView;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fa.baiboly.R;
import com.fa.baiboly.data.ColorManager;
import com.fa.baiboly.data.fandaharana.FandaharanaService;
import com.fa.baiboly.databinding.ActivityProgramDetailBinding;
import com.fa.baiboly.models.ProgramItem;
import com.fa.baiboly.models.Song;
import com.fa.baiboly.ui.fihirana.SongDetailActivity;
import com.fa.baiboly.ui.fanekena.FanekenaActivity;
import com.fa.baiboly.ui.reader.ProgramSession;
import com.fa.baiboly.ui.verses.VersesActivity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Détail d'un programme (Fandaharana) : liste d'items de types variés
 * (Bible, chants, prières, textes, liens...), réorganisables par
 * glisser-déposer, éditables, dupliquables, favoris, recherche.
 *
 * Lecture : chaque item s'ouvre dans son lecteur existant
 * (VersesActivity / SongDetailActivity / FanekenaActivity).
 */
public class ProgramDetailActivity extends AppCompatActivity {

    private ActivityProgramDetailBinding binding;
    private FandaharanaService service;
    private long programId;
    private String programName;
    private List<ProgramItem> items = new ArrayList<>();
    private List<ProgramItem> visibleItems = new ArrayList<>();
    private ItemAdapter adapter;
    private ItemTouchHelper touchHelper;
    private String searchQuery = "";
    private int dragTouchSlop = 24;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ColorManager.applyGlobalTheme(this);
        super.onCreate(savedInstanceState);
        binding = ActivityProgramDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        com.fa.baiboly.ui.common.GlassTopBar.install(this, binding.getRoot());

        service = new FandaharanaService(this);
        programId = getIntent().getLongExtra("programId", -1);
        programName = getIntent().getStringExtra("programName");

        if (programId == -1) { finish(); return; }

        setSupportActionBar(binding.toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowTitleEnabled(false);
        }
        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.toolbarTitle.setText(programName);

        dragTouchSlop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        binding.recyclerItems.setLayoutManager(new LinearLayoutManager(this));
        adapter = new ItemAdapter();
        binding.recyclerItems.setAdapter(adapter);

        // Drag & drop (inchangé)
        ItemTouchHelper.SimpleCallback callback = new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView,
                                  @NonNull RecyclerView.ViewHolder viewHolder,
                                  @NonNull RecyclerView.ViewHolder target) {
                int from = viewHolder.getBindingAdapterPosition();
                int to = target.getBindingAdapterPosition();

                // Le drag ne réordonne que les items visibles (non filtrés)
                if (from < 0 || to < 0
                        || from >= visibleItems.size()
                        || to >= visibleItems.size()) return false;

                ProgramItem moved = visibleItems.get(from);
                visibleItems.remove(from);
                visibleItems.add(to, moved);
                adapter.notifyItemMoved(from, to);

                // Fusionne le nouvel ordre des items visibles avec les items
                // masqués par la recherche, conservés à leur place relative.
                List<Long> visibleIds = new ArrayList<>();
                for (ProgramItem item : visibleItems) {
                    visibleIds.add(item.getId());
                }
                List<Long> merged = new ArrayList<>();
                int vi = 0;
                boolean inserted = false;
                for (ProgramItem item : items) {
                    boolean isVisible = false;
                    for (Long id : visibleIds) {
                        if (id.equals(item.getId())) { isVisible = true; break; }
                    }
                    if (isVisible) {
                        if (!inserted) {
                            // Insère le bloc des visibles à la place du 1er visible
                            merged.addAll(visibleIds);
                            inserted = true;
                        }
                        vi++;
                    } else {
                        merged.add(item.getId());
                    }
                }
                if (!inserted) merged.addAll(visibleIds);

                // Met à jour les positions locales puis persiste
                for (int i = 0; i < merged.size(); i++) {
                    for (ProgramItem item : items) {
                        if (item.getId() == merged.get(i)) {
                            item.setPosition(i);
                            break;
                        }
                    }
                }
                service.reorderItems(programId, merged);
                return true;
            }
            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {}
        };
        touchHelper = new ItemTouchHelper(callback);
        touchHelper.attachToRecyclerView(binding.recyclerItems);

        // Ajout : ouvre le menu des types lisibles
        binding.btnAddItem.setOnClickListener(v -> showAddMenu());

        // Lire tout : lecture de TOUS les items lisibles (vakiteny, hira,
        // fanekena) dans l'ordre, swipe pour passer au suivant
        binding.btnLireTout.setOnClickListener(v -> lireTout());

        loadItems();
    }

    // =========================================================
    // MENU : recherche
    // =========================================================

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_program_detail, menu);

        MenuItem searchItem = menu.findItem(R.id.action_search);
        SearchView searchView = (SearchView) searchItem.getActionView();
        searchView.setQueryHint("Hikaroka ...");
        searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {
                searchQuery = query;
                applyFilter();
                return true;
            }

            @Override
            public boolean onQueryTextChange(String newText) {
                searchQuery = newText;
                applyFilter();
                return true;
            }
        });
        searchView.setOnCloseListener(() -> {
            searchQuery = "";
            applyFilter();
            return false;
        });

        return true;
    }

    // Note attachée à ce programme (fandaharana)
    @Override
    public boolean onOptionsItemSelected(@NonNull android.view.MenuItem item) {
        if (item.getItemId() == R.id.action_note) {
            String refLabel = programName != null && !programName.isEmpty()
                    ? programName : "Fandaharana";
            com.fa.baiboly.ui.notes.NoteEditorActivity.open(this, null,
                    com.fa.baiboly.models.Note.TYPE_PROGRAM, refLabel,
                    "program:" + programId, null);
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void applyFilter() {
        visibleItems.clear();
        if (searchQuery == null || searchQuery.trim().isEmpty()) {
            visibleItems.addAll(items);
        } else {
            String q = searchQuery.toLowerCase().trim();
            for (ProgramItem item : items) {
                String title = item.getTitle() != null
                        ? item.getTitle().toLowerCase() : "";
                String desc = item.getDescription() != null
                        ? item.getDescription().toLowerCase() : "";
                String ref = item.getReference() != null
                        ? item.getReference().toLowerCase() : "";
                if (title.contains(q) || desc.contains(q) || ref.contains(q)) {
                    visibleItems.add(item);
                }
            }
        }
        adapter.notifyDataSetChanged();

        boolean empty = visibleItems.isEmpty();
        binding.emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        binding.recyclerItems.setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    // =========================================================
    // AJOUT : menu des types + formulaires adaptés
    // =========================================================

    private void showAddMenu() {
        new AddContentSheet(type -> {
            switch (type.id) {
                case "song":
                    showSongPicker();
                    break;
                case "fanekena":
                    showFanekenaPicker();
                    break;
                default:
                    showBiblePicker();
                    break;
            }
        }).show(getSupportFragmentManager(), "add_content");
    }

    /** Sélection Bible : livre -> chapitre -> versets (BottomSheet). */
    private void showBiblePicker() {
        new BiblePickerSheet((reference, title) -> {
            service.addItem(programId, "verse", reference, title);
            loadItems();
            Toast.makeText(this, " : " + title, Toast.LENGTH_SHORT).show();
        }).show(getSupportFragmentManager(), "bible_picker");
    }

    /** Sélection chant : recherche + choix (BottomSheet). */
    private void showSongPicker() {
        new SongPickerSheet(song -> {
            String ref = song.getId();
            String title = song.getNumber() + ". " + song.getTitle();
            service.addItem(programId, "song", ref, title);
            loadItems();
            Toast.makeText(this, R.string.program_detail_hira_voaongona, Toast.LENGTH_SHORT).show();
        }).show(getSupportFragmentManager(), "song_picker");
    }

    /** Sélection fanekena : liste des credos disponibles (BottomSheet). */
    private void showFanekenaPicker() {
        new FanekenaPickerSheet((code, displayName) -> {
            service.addItem(programId, "fanekena", code, displayName);
            loadItems();
            Toast.makeText(this, R.string.program_detail_fanekena_voaongona, Toast.LENGTH_SHORT).show();
        }).show(getSupportFragmentManager(), "fanekena_picker");
    }

    // =========================================================
    // LECTURE : chaque item s'ouvre dans son lecteur existant
    // =========================================================

    private void openItem(ProgramItem item) {
        // Clic sur un item -> TOUTE la session du programme, ancrée dessus :
        // le swipe (dans les deux sens) fait découvrir les autres items.
        List<ProgramSession.Item> session = new ArrayList<>();
        int anchor = -1;
        int readableCount = 0;
        for (ProgramItem it : items) {
            if (!ProgramContentTypes.isReadable(it.getType())) continue;
            if (it.getId() == item.getId()) anchor = readableCount;
            readableCount++;
            session.add(new ProgramSession.Item(
                    it.getType(),
                    it.getReference(),
                    it.getTitle() != null ? it.getTitle() : it.getReference()));
        }

        if (anchor >= 0 && !session.isEmpty()) {
            int runStart = ProgramSession.runStart(session, anchor);
            ProgramSession.openReader(this, ProgramSession.encode(session),
                    runStart, anchor - runStart);
            return;
        }

        // Item non lisible (ancien type) : ouverture directe comme avant
        switch (item.getType() != null ? item.getType() : "verse") {
            case "song":
                SongDetailActivity.open(this, item.getReference(),
                        item.getTitle() != null ? item.getTitle() : "");
                animateForward();
                break;
            case "fanekena":
                Intent fanekenaIntent =
                        new Intent(this, FanekenaActivity.class);
                fanekenaIntent.putExtra("code", item.getReference());
                startActivity(fanekenaIntent);
                animateForward();
                break;
            default:
                // Bible et tout autre type : référence lue par VersesActivity
                Intent intent = new Intent(this, VersesActivity.class);
                intent.putExtra("reading", item.getReference());
                startActivity(intent);
                animateForward();
                break;
        }
    }

    /** Animation d'ouverture (utilisée à chaque changement d'activity) :
     *  glissement horizontal opaque, pas de fondu -> pas de flash. */
    private void animateForward() {
        overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
    }

    private void lireTout() {
        // Session = TOUS les items lisibles dans l'ordre du programme.
        // Le lecteur adapté à chaque type s'enchaîne au swipe.
        List<ProgramSession.Item> session = buildReadableSession();

        if (session.isEmpty()) {
            Toast.makeText(this,
                    R.string.program_detail_tsy_misy_azo_vakiana_ao_amin_ny_fandaharana,
                    Toast.LENGTH_SHORT).show();
            return;
        }

        ProgramSession.openReader(this, ProgramSession.encode(session), 0);
    }

    /** Tous les items lisibles du programme, dans l'ordre affiché. */
    private List<ProgramSession.Item> buildReadableSession() {
        List<ProgramSession.Item> session = new ArrayList<>();
        for (ProgramItem item : items) {
            if (ProgramContentTypes.isReadable(item.getType())) {
                session.add(new ProgramSession.Item(
                        item.getType(),
                        item.getReference(),
                        item.getTitle() != null ? item.getTitle() : item.getReference()));
            }
        }
        return session;
    }

    // =========================================================
    // CHARGEMENT / ORDRE
    // =========================================================

    private void loadItems() {
        items = service.getItemsForProgram(programId);
        applyFilter();
        updateLireToutVisibility();
    }

    private void updateLireToutVisibility() {
        // Le bouton s'affiche dès qu'au moins un item est lisible
        boolean hasReadable = false;
        for (ProgramItem item : items) {
            if (ProgramContentTypes.isReadable(item.getType())) {
                hasReadable = true;
                break;
            }
        }
        binding.btnLireTout.setVisibility(
                hasReadable ? View.VISIBLE : View.GONE);
    }

    private void saveOrder() {
        List<Long> ids = new ArrayList<>();
        for (ProgramItem item : items) { ids.add(item.getId()); }
        service.reorderItems(programId, ids);
    }
    // =========================================================
    // ÉDITION / SUPPRESSION / DUPLICATION
    // =========================================================

    private void showEditDialog(ProgramItem item) {
        AlertDialog dialog = new AlertDialog.Builder(this).create();
        View view = getLayoutInflater().inflate(R.layout.dialog_item_details, null);

        EditText inputTitle = view.findViewById(R.id.inputTitle);
        EditText inputDescription = view.findViewById(R.id.inputDescription);

        inputTitle.setText(item.getTitle());
        inputDescription.setText(item.getDescription());

        view.findViewById(R.id.btnConfirm).setOnClickListener(v -> {
            String title = inputTitle.getText().toString().trim();
            String desc = inputDescription.getText().toString().trim();
            if (title.isEmpty()) {
                Toast.makeText(this, R.string.program_detail_ampidiro_ny_lohateny, Toast.LENGTH_SHORT).show();
                return;
            }
            service.updateItemDetails(item.getId(), title, desc, item.isFavorite());
            loadItems();
            dialog.dismiss();
        });

        view.findViewById(R.id.btnCancel).setOnClickListener(v -> dialog.dismiss());

        dialog.setView(view);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(
                    android.R.color.transparent);
        }
        dialog.show();
    }

    private void confirmDelete(ProgramItem item) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.common_fafao_2)
                .setMessage(getString(R.string.program_detail_delete_message,
                        item.getTitle() != null
                                ? item.getTitle() : item.getReference()))
                .setPositiveButton(R.string.common_eny, (d, w) -> {
                    service.removeItem(item.getId());
                    loadItems();
                })
                .setNegativeButton(R.string.common_tsia, null)
                .show();
    }

    // =========================================================
    // ADAPTER
    // =========================================================

    class ItemAdapter extends RecyclerView.Adapter<ItemAdapter.VH> {

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_program_item, parent, false);
            return new VH(view);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            ProgramItem item = visibleItems.get(position);

            int color = ContextCompat.getColor(holder.itemView.getContext(),
                    ProgramContentTypes.colorResOf(item.getType()));

            holder.textTitle.setText(item.getTitle() != null
                    ? item.getTitle() : item.getReference());
            String typeLabel = getString(ProgramContentTypes.labelResOf(item.getType()));
            String refLabel = itemReferenceLabel(item);
            holder.textType.setText(refLabel.isEmpty()
                    ? typeLabel : typeLabel + " · " + refLabel);

            if (item.getDescription() != null && !item.getDescription().isEmpty()) {
                holder.textDescription.setText(item.getDescription());
                holder.textDescription.setVisibility(View.VISIBLE);
            } else {
                holder.textDescription.setVisibility(View.GONE);
            }

            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(color);
            holder.typeIconBg.setBackground(circle);
            holder.typeIcon.setImageResource(
                    ProgramContentTypes.iconOf(item.getType()));

            // Favori
            holder.imgFavorite.setVisibility(
                    item.isFavorite() ? View.VISIBLE : View.GONE);
            holder.btnFavorite.setImageResource(item.isFavorite()
                    ? R.drawable.ic_star_filled : R.drawable.ic_star_outline);

            holder.btnFavorite.setOnClickListener(v -> {
                service.toggleFavorite(item.getId(), !item.isFavorite());
                loadItems();
            });

            // Duplication
            holder.btnDuplicate.setOnClickListener(v -> {
                service.duplicateItem(item);
                loadItems();
                Toast.makeText(ProgramDetailActivity.this,
                        R.string.program_detail_dikany, Toast.LENGTH_SHORT).show();
            });

            // Clic -> lecture dans le lecteur existant
            holder.card.setOnClickListener(v -> openItem(item));

            // Clic long -> édition (titre + description)
            holder.card.setOnLongClickListener(v -> {
                showEditDialog(item);
                return true;
            });

            holder.dragHandle.setOnTouchListener((v, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    touchHelper.startDrag(holder);
                }
                return false;
            });

            // Glisser-déposer depuis toute la carte (pas seulement la poignée).
            holder.card.setOnTouchListener((v, event) -> {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        holder.downX = event.getRawX();
                        holder.downY = event.getRawY();
                        holder.startingDrag = false;
                        return false;
                    case MotionEvent.ACTION_MOVE:
                        if (!holder.startingDrag
                                && Math.hypot(event.getRawX() - holder.downX,
                                        event.getRawY() - holder.downY) > dragTouchSlop) {
                            holder.startingDrag = true;
                            touchHelper.startDrag(holder);
                            return true;
                        }
                        return holder.startingDrag;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        boolean wasDragging = holder.startingDrag;
                        holder.startingDrag = false;
                        return wasDragging;
                    default:
                        return false;
                }
            });

            holder.btnRemove.setOnClickListener(v ->
                    confirmDelete(item));
        }

        /** Référence affichée : verset (Jao 3:16), chant (FFPM 171)… */
        private String itemReferenceLabel(ProgramItem item) {
            String ref = item.getReference();
            if (ref == null || ref.trim().isEmpty()) return "";
            if ("song".equals(item.getType())) {
                // Référence stockée : "<sokajy>_<laharana>" (ex. ffpm_171).
                int sep = ref.indexOf('_');
                String book = sep > 0 ? ref.substring(0, sep) : ref;
                String number = sepNumber(ref);
                String label = com.fa.baiboly.data.litorjia.ReferenceResolver
                        .displaySongBook(book);
                return number.isEmpty() ? label : label + " " + number;
            }
            return ref.trim();
        }

        private String sepNumber(String ref) {
            int sep = ref.indexOf('_');
            return sep > 0 && sep + 1 < ref.length() ? ref.substring(sep + 1) : "";
        }

        @Override
        public int getItemCount() { return visibleItems.size(); }

        class VH extends RecyclerView.ViewHolder {
            View typeIconBg, card;
            ImageView typeIcon, imgFavorite;
            // dragHandle est un ImageView dans item_program_item.xml
            // (un cast en ImageButton => ClassCastException au premier item)
            ImageView dragHandle;
            ImageButton btnRemove, btnFavorite, btnDuplicate;
            TextView textTitle, textType, textDescription;
            float downX, downY;
            boolean startingDrag;
            VH(View view) {
                super(view);
                card = view.findViewById(R.id.cardItem);
                typeIconBg = view.findViewById(R.id.typeIconBg);
                typeIcon = view.findViewById(R.id.typeIcon);
                dragHandle = view.findViewById(R.id.dragHandle);
                btnRemove = view.findViewById(R.id.btnRemove);
                btnFavorite = view.findViewById(R.id.btnFavorite);
                btnDuplicate = view.findViewById(R.id.btnDuplicate);
                imgFavorite = view.findViewById(R.id.imgFavorite);
                textTitle = view.findViewById(R.id.textTitle);
                textType = view.findViewById(R.id.textType);
                textDescription = view.findViewById(R.id.textDescription);
            }
        }
    }
}
