package dev.ocl.client.script.js;

import java.util.List;

/** Значение, за которым стоит объект «снаружи» скрипта (например, объект Java). Движок спрашивает у него строку, равенство и перебор. */
public interface HostObject {
    String hostString();
    boolean hostSame(Object other);
    /** Элементы для for…of и spread; null — перебирать нельзя. */
    List<Object> hostIterate(Interp in);
}
