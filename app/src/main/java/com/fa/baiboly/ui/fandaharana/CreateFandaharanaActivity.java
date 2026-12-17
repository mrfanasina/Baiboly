package com.fa.baiboly.ui.fandaharana;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fa.baiboly.R;
import com.fa.baiboly.data.ColorManager;
import com.fa.baiboly.data.MofonainaRepository;
import com.fa.baiboly.data.fandaharana.FandaharanaService;
import com.fa.baiboly.data.litorjia.LitorjiaRepository;
import com.fa.baiboly.data.litorjia.Program;
import com.fa.baiboly.data.litorjia.ProgramGenerator;
import com.fa.baiboly.data.litorjia.TemplateCatalog;
import com.fa.baiboly.databinding.ActivityCreateFandaharanaBinding;
import com.fa.baiboly.models.MofonainaData;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Écran « Hamorona Fandaharana » : choix du type — Tsotra, Fianakaviana,
 * Litorjia I à IV — puis nom et date, avant création.
 */
public class CreateFandaharanaActivity extends AppCompatActivity {

    private ActivityCreateFandaharanaBinding binding;
    private final List<Choice> choices = new ArrayList<>();
    private ChoiceAdapter adapter;
    private String selectedId = "tsotra";
    private String isoDate;
    private boolean creating = false;

    private static final String MOFONAINA_URL = "https://www.fjkm.mg";

    static final class Choice {
        final String id;
        final String title;
        final String desc;
        final int iconRes;
        Choice(String id, String title, String desc, int iconRes) {
            this.id = id; this.title = title; this.desc = desc; this.iconRes = iconRes;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ColorManager.applyGlobalTheme(this);
        super.onCreate(savedInstanceState);
        binding = ActivityCreateFandaharanaBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setSupportActionBar(binding.toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(false);
            getSupportActionBar().setDisplayShowTitleEnabled(false);
        }
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        buildChoices();
        binding.recyclerTypes.setLayoutManager(new LinearLayoutManager(this));
        adapter = new ChoiceAdapter();
        binding.recyclerTypes.setAdapter(adapter);

        // Date : par défaut le prochain dimanche
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        Calendar cal = Calendar.getInstance();
        int today = cal.get(Calendar.DAY_OF_WEEK);
        int daysToSunday = (Calendar.SUNDAY - today + 7) % 7;
        cal.add(Calendar.DAY_OF_MONTH, daysToSunday);
        Date initial = cal.getTime();
        isoDate = fmt.format(initial);
        binding.inputDate.setText(displayDate(initial));
        fillDefaultName();
        binding.inputDate.setOnClickListener(v -> {
            Calendar c = Calendar.getInstance();
            try { c.setTime(fmt.parse(isoDate)); } catch (Exception ignored) {}
            new android.app.DatePickerDialog(this, (dp, y, m, d) -> {
                c.set(y, m, d);
                isoDate = fmt.format(c.getTime());
                binding.inputDate.setText(displayDate(c.getTime()));
                fillDefaultName();
            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH),
                    c.get(Calendar.DAY_OF_MONTH)).show();
        });

        binding.btnCreate.setOnClickListener(v -> confirmCreate());
    }

    private void buildChoices() {
        choices.clear();
        choices.add(new Choice("tsotra", getString(R.string.fd_type_tsotra),
                getString(R.string.fd_type_tsotra_desc), R.drawable.ic_bible));
        choices.add(new Choice("fianakaviana", getString(R.string.fd_type_fianakaviana),
                getString(R.string.fd_type_fianakaviana_desc), R.drawable.ic_note));
        LitorjiaRepository repo = new LitorjiaRepository(this);
        for (TemplateCatalog.TemplateInfo t : repo.templates()) {
            if (!"litorjia".equals(t.kind)) continue;
            int num = 0;
            try { num = Integer.parseInt(t.id.replaceAll("[^0-9]", "")); } catch (Exception ignored) {}
            String preview = TemplateCatalog.preview(repo.templateTree(t.id));
            choices.add(new Choice(t.id,
                    getString(R.string.fd_type_litorjia, num),
                    getString(R.string.fd_type_litorjia_desc, preview),
                    R.drawable.lit_ic_creed));
        }
    }

    private void fillDefaultName() {
        String guess = defaultName(isoDate);
        if (binding.inputName.getText() == null || binding.inputName.getText().length() == 0
                || binding.inputName.getTag() != null) {
            binding.inputName.setText(guess);
            binding.inputName.setTag("auto");
        }
    }

    private String defaultName(String iso) {
        try {
            String[] p = iso.split("-");
            int y = Integer.parseInt(p[0]);
            int m = Integer.parseInt(p[1]);
            int d = Integer.parseInt(p[2]);
            Calendar c = Calendar.getInstance();
            c.set(y, m - 1, d);
            String[] months = {"Janoary", "Febroary", "Martsa", "Aprily", "Mey",
                    "Jona", "Jolay", "Aogositra", "Septambra", "Oktobra",
                    "Novambra", "Desambra"};
            String[] dow = {"Alahady", "Alatsinainy", "Talata", "Alaroby",
                    "Alakamisy", "Zoma", "Asabotsy"};
            int idx = c.get(Calendar.DAY_OF_WEEK) - 1;
            return (idx >= 0 && idx < 7 ? dow[idx] : "Fivoriana")
                    + " " + d + " " + months[m - 1];
        } catch (Exception e) {
            return "Fivoriana";
        }
    }

    private String displayDate(Date d) {
        Calendar c = Calendar.getInstance();
        c.setTime(d);
        String[] months = {"Janoary", "Febroary", "Martsa", "Aprily", "Mey",
                "Jona", "Jolay", "Aogositra", "Septambra", "Oktobra",
                "Novambra", "Desambra"};
        return c.get(Calendar.DAY_OF_MONTH) + " " + months[c.get(Calendar.MONTH)]
                + " " + c.get(Calendar.YEAR);
    }

    private void confirmCreate() {
        if (creating) return;
        EditText nameInput = binding.inputName;
        String name = nameInput.getText() == null ? "" : nameInput.getText().toString().trim();
        if (name.isEmpty()) {
            Toast.makeText(this, R.string.fd_name, Toast.LENGTH_SHORT).show();
            return;
        }
        if ("tsotra".equals(selectedId)) {
            long id = new FandaharanaService(this).createProgram(name);
            Intent i = new Intent(this, ProgramDetailActivity.class);
            i.putExtra("programId", id);
            i.putExtra("programName", name);
            startActivity(i);
            finish();
            return;
        }
        if ("fianakaviana".equals(selectedId)) {
            creating = true;
            binding.btnCreate.setEnabled(false);
            binding.btnCreate.setText(R.string.fd_loading_mofonaina);
            new Thread(() -> {
                MofonainaData data = null;
                try {
                    MofonainaRepository repo = new MofonainaRepository(getApplicationContext());
                    try { data = repo.getFromCache(); } catch (Exception ignored) {}
                    if (data == null) {
                        try { data = repo.get(MOFONAINA_URL); } catch (Exception ignored) {}
                    }
                } catch (Exception ignored) {}
                final MofonainaData result = data;
                runOnUiThread(() -> {
                    Program p = new ProgramGenerator(CreateFandaharanaActivity.this)
                            .generateFianakaviana(CreateFandaharanaActivity.this,
                                    isoDate, name, result);
                    finishCreation(p);
                });
            }, "fianakaviana-gen").start();
            return;
        }
        Program p = new ProgramGenerator(this).generate(this, isoDate, selectedId, name);
        finishCreation(p);
    }

    private void finishCreation(com.fa.baiboly.data.litorjia.Program p) {
        creating = false;
        binding.btnCreate.setEnabled(true);
        binding.btnCreate.setText(R.string.fd_create);
        if (p == null) {
            Toast.makeText(this, R.string.fd_create_failed, Toast.LENGTH_LONG).show();
            return;
        }
        startActivity(ProgramCulteActivity.intent(this, p.id));
        finish();
    }

    // =========================================================
    // Adapter des 6 cartes de type
    // =========================================================

    class ChoiceAdapter extends RecyclerView.Adapter<ChoiceAdapter.VH> {
        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_create_type, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            Choice c = choices.get(position);
            h.title.setText(c.title);
            h.desc.setText(c.desc);
            h.icon.setImageResource(c.iconRes);
            boolean on = c.id.equals(selectedId);
            h.card.setStrokeWidth(on ? 3 : 1);
            h.card.setStrokeColor(androidx.core.content.ContextCompat.getColor(
                    h.itemView.getContext(), on ? R.color.teal_200 : R.color.card_stroke));
            h.card.setAlpha(on ? 1f : 0.85f);
            h.card.setOnClickListener(v -> {
                selectedId = c.id;
                notifyDataSetChanged();
            });
        }

        @Override
        public int getItemCount() { return choices.size(); }

        class VH extends RecyclerView.ViewHolder {
            com.google.android.material.card.MaterialCardView card;
            ImageView icon;
            TextView title, desc;
            VH(View v) {
                super(v);
                card = (com.google.android.material.card.MaterialCardView) v;
                icon = v.findViewById(R.id.typeIcon);
                title = v.findViewById(R.id.typeTitle);
                desc = v.findViewById(R.id.typeDesc);
            }
        }
    }
}
