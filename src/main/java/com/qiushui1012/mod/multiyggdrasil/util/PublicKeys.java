package com.qiushui1012.mod.multiyggdrasil.util;

import java.security.PublicKey;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Holds every public key trusted by the mod. The Mojang key is registered by
 * {@link com.qiushui1012.mod.multiyggdrasil.auth.MultiYggdrasilMcSessionService},
 * external providers add theirs while the configuration is parsed.
 */
public final class PublicKeys {
    public static final List<PublicKey> ALL = new CopyOnWriteArrayList<PublicKey>();

    private PublicKeys() {
    }
}
