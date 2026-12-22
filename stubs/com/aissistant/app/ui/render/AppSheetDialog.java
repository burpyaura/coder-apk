package com.aissistant.app.ui.render;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.view.View;
import android.widget.EditText;
import com.aissistant.app.ui.theme.AppTheme;

/** Compile-time stub only. Not packaged in the APK. */
public final class AppSheetDialog {
    public static final class SheetItem {
        public SheetItem(int id, String label, int iconRes, boolean destructive, Runnable onClick) {}
        public SheetItem(int id, String label, String subtitle, int iconRes, String badge, boolean destructive, Runnable onClick) {}
    }

    public interface FormSubmitListener {
        boolean onSubmit(Dialog dialog);
    }

    public interface ChecklistSubmitListener {
        boolean onSubmit(Dialog dialog, boolean[] checked);
    }

    public static EditText styledInput(Context ctx, AppTheme.ThemePalette palette, String hint) { return null; }

    public static Dialog showCustomSheet(Context ctx, AppTheme.ThemePalette palette, boolean bottom,
            View content, DialogInterface.OnCancelListener onCancel, DialogInterface.OnDismissListener onDismiss) { return null; }

    public static Dialog showForm(Context ctx, AppTheme.ThemePalette palette, String title, String message,
            View content, String submitLabel, boolean flag, String cancelLabel,
            FormSubmitListener listener, Runnable onCancel) { return null; }

    public static Dialog showActionSheet(Context ctx, AppTheme.ThemePalette palette, String title,
            String subtitle, java.util.List<SheetItem> items) { return null; }
}
