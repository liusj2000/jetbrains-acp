package com.agentport.jetbrains;

import java.util.HashMap;
import java.util.Map;
import java.util.prefs.AbstractPreferences;
import java.util.prefs.Preferences;
import java.util.prefs.PreferencesFactory;

/** Separate test JVMs must not read or write personal preferences or the Windows registry. */
public final class TestPreferences implements PreferencesFactory {
    private final Node user = new Node(null, "");
    private final Node system = new Node(null, "");
    public Preferences userRoot() { return user; }
    public Preferences systemRoot() { return system; }

    private static final class Node extends AbstractPreferences {
        private final Map<String, String> entries = new HashMap<>();
        Node(Node parent, String name) { super(parent, name); }
        protected void putSpi(String key, String value) { entries.put(key, value); }
        protected String getSpi(String key) { return entries.get(key); }
        protected void removeSpi(String key) { entries.remove(key); }
        protected void removeNodeSpi() { entries.clear(); }
        protected String[] keysSpi() { return entries.keySet().toArray(new String[0]); }
        protected String[] childrenNamesSpi() { return new String[0]; }
        protected AbstractPreferences childSpi(String name) { return new Node(this, name); }
        protected void syncSpi() { }
        protected void flushSpi() { }
    }
}
