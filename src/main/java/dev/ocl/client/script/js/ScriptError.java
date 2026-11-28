package dev.ocl.client.script.js;

/** Ошибка разбора или фатальная ошибка выполнения (лимит операций). try/catch скрипта её не ловит. */
public final class ScriptError extends RuntimeException {
    public final int line;

    public ScriptError(String message, int line) {
        super(message, null, false, false);
        this.line = line;
    }

    @Override
    public String getMessage() { return line > 0 ? super.getMessage() + " (строка " + line + ")" : super.getMessage(); }
}
