package com.fa.baiboly.data.transfer;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Journal du transfert WiFi.
 *
 * Les événements importants (création du hotspot, IP, URL du QR, scan,
 * connexion WiFi, manifest, éléments reçus/envoyés, erreurs) sont gardés
 * en mémoire et dans {@code filesDir/transfer_log.txt}. On peut le lire
 * et le partager depuis l'écran Famindrana (menu ⋮ → Journal du
 * transfert), sans ordinateur ni logcat.
 */
public final class TransferLog {

    private static final String TAG = "BaibolyTransfer";
    private static final String FILE_NAME = "transfer_log.txt";
    /** Le fichier reste petit : on ne garde que les derniers événements. */
    private static final int MAX_LINES = 800;

    private static final List<String> sLines = new ArrayList<>();
    private static Context sContext;

    private TransferLog() {
    }

    /** À appeler une fois (Application ou écran de transfert). */
    public static synchronized void init(Context context) {
        if (sContext != null) return;
        sContext = context.getApplicationContext();
        load();
    }

    /** Ajoute une ligne horodatée (thread-safe, appelable de partout). */
    public static synchronized void add(String tag, String message) {
        String time = new SimpleDateFormat("dd/MM HH:mm:ss", Locale.US)
                .format(new Date());
        String line = time + "  [" + tag + "] " + (message == null ? "" : message);
        sLines.add(line);
        while (sLines.size() > MAX_LINES) sLines.remove(0);
        Log.i(TAG, line);
        save();
    }

    /** Tout le journal, une ligne par événement. */
    public static synchronized String text() {
        if (sLines.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String line : sLines) {
            sb.append(line).append('\n');
        }
        return sb.toString();
    }

    /** Efface le journal (fichier compris). */
    public static synchronized void clear() {
        sLines.clear();
        save();
        add("APP", "Journal effacé");
    }

    private static void load() {
        if (sContext == null) return;
        File file = new File(sContext.getFilesDir(), FILE_NAME);
        if (!file.exists()) return;
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(
                    new InputStreamReader(new FileInputStream(file), "UTF-8"));
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isEmpty()) sLines.add(line);
            }
            while (sLines.size() > MAX_LINES) sLines.remove(0);
        } catch (Exception ignored) {
        } finally {
            try {
                if (reader != null) reader.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static void save() {
        if (sContext == null) return;
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(new File(sContext.getFilesDir(), FILE_NAME), false);
            for (String line : sLines) {
                out.write(line.getBytes("UTF-8"));
                out.write('\n');
            }
        } catch (Exception ignored) {
        } finally {
            try {
                if (out != null) out.close();
            } catch (Exception ignored) {
            }
        }
    }
}
