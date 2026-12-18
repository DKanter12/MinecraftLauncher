package org.example.launcher.application.importer;

import org.example.launcher.i18n.Lang;

/**
 * Small wrapper around {@link Lang#tr(String, Object...)} used by import
 * diagnostics. Keeping it in one place makes analyzer code shorter and
 * avoids accidental non-UTF-8 literals.
 */
final class LangHelper {
    private LangHelper() {
    }

    static String tr(String key, Object... args) {
        try {
            return Lang.tr(key, args);
        } catch (RuntimeException e) {
            return args.length == 0 ? key : key + " " + java.util.Arrays.toString(args);
        }
    }
}
