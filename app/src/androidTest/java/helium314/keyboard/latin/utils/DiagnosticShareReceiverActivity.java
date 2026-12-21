// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils;

import android.app.Activity;
import android.net.Uri;
import android.os.Bundle;
import android.widget.TextView;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Separate test APK UID. Reads only synthetic files and never forwards them. */
public final class DiagnosticShareReceiverActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Uri report = Uri.parse(getIntent().getStringExtra("report_uri"));
        Uri sibling = Uri.parse(getIntent().getStringExtra("sibling_uri"));
        boolean read = false, writeDenied = false, siblingDenied = false;
        try (InputStream in = getContentResolver().openInputStream(report)) {
            read = in != null && "synthetic report".equals(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (Exception ignored) {}
        try (OutputStream ignored = getContentResolver().openOutputStream(report, "w")) {
            writeDenied = false;
        } catch (Exception expected) { writeDenied = true; }
        try (InputStream ignored = getContentResolver().openInputStream(sibling)) {
            siblingDenied = false;
        } catch (Exception expected) { siblingDenied = true; }
        TextView result = new TextView(this);
        result.setText("Synthetic transport " + (read ? "read_ok" : "read_denied")
                + (writeDenied ? " write_denied" : " write_allowed")
                + (siblingDenied ? " sibling_denied" : " sibling_allowed"));
        setContentView(result);
    }
}
