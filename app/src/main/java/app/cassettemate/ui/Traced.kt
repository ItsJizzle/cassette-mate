package app.cassettemate.ui

/** Marks [block] as [name] in a system trace (atrace/Perfetto), to see where the time goes; free when not tracing. */
inline fun <T> traced(name: String, block: () -> T): T {
    android.os.Trace.beginSection(name)
    try { return block() } finally { android.os.Trace.endSection() }
}
