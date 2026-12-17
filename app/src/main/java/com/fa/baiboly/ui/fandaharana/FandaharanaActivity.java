package com.fa.baiboly.ui.fandaharana;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fa.baiboly.R;
import com.fa.baiboly.data.ColorManager;
import com.fa.baiboly.data.fandaharana.FandaharanaService;
import com.fa.baiboly.data.litorjia.LitorjiaRepository;
import com.fa.baiboly.databinding.ActivityFandaharanaBinding;
import com.fa.baiboly.models.Program;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Écran unique « Fandaharana » : regroupe les anciens programmes tsotra
 * (base fandaharana) et les programmes de culte (Litorjia I–IV, Fianakaviana)
 * dans une seule liste. Le bouton + ouvre l'écran « Hamorona Fandaharana ».
 */
public class FandaharanaActivity extends AppCompatActivity {

    private ActivityFandaharanaBinding binding;
    private FandaharanaService service;
    private LitorjiaRepository litorjiaRepo;
    private final List<Row> rows = new ArrayList<>();
    private ProgramAdapter adapter;

    private static final int[] COLORS = {
            R.color.program_color_purple, R.color.program_color_blue,
            R.color.program_color_green, R.color.program_color_red,
            R.color.program_color_orange, R.color.program_color_pink,
    };

    /** Une ligne de la liste : soit un programme tsotra, soit un programme de culte. */
    static final class Row {
        boolean culte;
        long oldId;
        String culteId;
        String name;
        String meta;
        long time;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ColorManager.applyGlobalTheme(this);
        super.onCreate(savedInstanceState);
        binding = ActivityFandaharanaBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        com.fa.baiboly.ui.common.GlassTopBar.install(this, binding.getRoot());

        WindowManager.LayoutParams params = getWindow().getAttributes();
        params.preferredRefreshRate = 120.0f;
        getWindow().setAttributes(params);

        service = new FandaharanaService(this);
        litorjiaRepo = new LitorjiaRepository(this);

        setSupportActionBar(binding.toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowTitleEnabled(false);
        }
        binding.toolbar.setNavigationOnClickListener(v -> finish());
        if (binding.toolbarTitle != null) {
            binding.toolbarTitle.setText(R.string.common_fandaharana);
        }

        binding.recyclerPrograms.setLayoutManager(new LinearLayoutManager(this));
        adapter = new ProgramAdapter();
        binding.recyclerPrograms.setAdapter(adapter);

        binding.fabAdd.setOnClickListener(v ->
                startActivity(new Intent(this, CreateFandaharanaActivity.class)));

        loadPrograms();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadPrograms();
    }

    private void loadPrograms() {
        rows.clear();

        // Anciens programmes tsotra
        for (Program p : service.getAllPrograms()) {
            Row r = new Row();
            r.culte = false;
            r.oldId = p.getId();
            r.name = p.getName();
            r.meta = getString(p.getItemCount() == 1
                    ? R.string.fandaharana_item_one : R.string.fandaharana_item_many,
                    p.getItemCount());
            r.time = p.getCreatedAt();
            rows.add(r);
        }

        // Programmes de culte (Litorjia / Fianakaviana)
        for (com.fa.baiboly.data.litorjia.Program p : litorjiaRepo.getAllPrograms()) {
            Row r = new Row();
            r.culte = true;
            r.culteId = p.id;
            r.name = p.title;
            StringBuilder meta = new StringBuilder();
            if (p.serviceDate != null && !p.serviceDate.isEmpty()) {
                meta.append(p.serviceDate).append(" · ");
            }
            String label = litorjiaRepo.templateLabel(p.templateId);
            meta.append(label == null ? getString(R.string.common_fandaharana) : label);
            r.meta = meta.toString();
            r.time = p.updatedAt;
            rows.add(r);
        }

        Collections.sort(rows, (a, b) -> Long.compare(b.time, a.time));
        adapter.notifyDataSetChanged();

        binding.emptyState.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
        binding.recyclerPrograms.setVisibility(rows.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void showRenameDialog(Row row) {
        AlertDialog dialog = new AlertDialog.Builder(this).create();
        View view = getLayoutInflater().inflate(R.layout.dialog_create_program, null);
        EditText input = view.findViewById(R.id.inputName);
        input.setText(row.name);
        TextView title = view.findViewById(R.id.dialogTitle);
        title.setText(R.string.fandaharana_manova_anarana);

        view.findViewById(R.id.btnConfirm).setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty()) return;
            if (row.culte) {
                litorjiaRepo.renameProgram(row.culteId, name, null);
            } else {
                service.updateProgram(row.oldId, name);
            }
            loadPrograms();
            dialog.dismiss();
        });
        view.findViewById(R.id.btnCancel).setOnClickListener(v -> dialog.dismiss());

        dialog.setView(view);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        dialog.show();
    }

    private int getColorForIndex(int index) {
        return ContextCompat.getColor(this, COLORS[index % COLORS.length]);
    }

    // =========================================================
    // ADAPTER
    // =========================================================

    class ProgramAdapter extends RecyclerView.Adapter<ProgramAdapter.VH> {

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_program, parent, false);
            return new VH(view);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            Row row = rows.get(position);
            int color = getColorForIndex(position);

            holder.textName.setText(row.name);
            holder.textCount.setText(row.meta);

            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(color);
            holder.iconBg.setBackground(circle);

            holder.card.setOnClickListener(v -> {
                if (row.culte) {
                    ProgramCulteActivity.open(FandaharanaActivity.this, row.culteId);
                } else {
                    Intent intent = new Intent(FandaharanaActivity.this, ProgramDetailActivity.class);
                    intent.putExtra("programId", row.oldId);
                    intent.putExtra("programName", row.name);
                    startActivity(intent);
                }
            });

            holder.card.setOnLongClickListener(v -> {
                showRenameDialog(row);
                return true;
            });

            holder.btnDelete.setOnClickListener(v -> {
                new AlertDialog.Builder(FandaharanaActivity.this)
                        .setTitle(R.string.common_fafao_2)
                        .setMessage(R.string.fandaharana_hofafana_io_fandaharana_io)
                        .setPositiveButton(R.string.common_eny, (d, w) -> {
                            if (row.culte) {
                                litorjiaRepo.deleteProgram(row.culteId);
                            } else {
                                service.deleteProgram(row.oldId);
                            }
                            loadPrograms();
                        })
                        .setNegativeButton(R.string.common_tsia, null)
                        .show();
            });
        }

        @Override
        public int getItemCount() { return rows.size(); }

        class VH extends RecyclerView.ViewHolder {
            View iconBg;
            TextView textName, textCount;
            View card;
            ImageView btnDelete;
            VH(View view) {
                super(view);
                card = view.findViewById(R.id.cardProgram);
                iconBg = view.findViewById(R.id.programIconBg);
                textName = view.findViewById(R.id.textProgramName);
                textCount = view.findViewById(R.id.textItemCount);
                btnDelete = view.findViewById(R.id.btnDelete);
            }
        }
    }
}
