package com.qiushui1012.mod.multiyggdrasil.auth;

import com.google.common.base.Strings;
import com.google.common.collect.Iterables;
import com.google.common.collect.Sets;
import com.mojang.authlib.GameProfileRepository;
import com.mojang.authlib.HttpDiscoveryService;
import com.mojang.authlib.ProfileLookupCallback;
import com.mojang.authlib.exceptions.MinecraftClientException;
import com.mojang.authlib.minecraft.client.MinecraftClient;
import com.mojang.authlib.services.ProfileNotFoundException;
import com.mojang.authlib.services.response.NameAndId;
import com.mojang.logging.LogUtils;
import com.qiushui1012.mod.multiyggdrasil.source.BaseYggdrasilSource;
import com.qiushui1012.mod.multiyggdrasil.source.YggdrasilSourceType;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.net.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** 仅将本批次尚未找到的角色名提交给后续认证源。 */
public final class MultiYggdrasilGameProfileRepo implements GameProfileRepository {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int ENTRIES_PER_PAGE = 2;
    private static final int MAX_FAIL_COUNT_PER_ENV = 3;
    private static final int DELAY_BETWEEN_PAGES = 100;
    private static final int DELAY_BETWEEN_FAILURES = 750;

    private final MinecraftClient client;
    private final List<String> searchPageUrls = new ArrayList<>();
    private final List<String> nameLookupUrls = new ArrayList<>();

    MultiYggdrasilGameProfileRepo(Proxy proxy, List<BaseYggdrasilSource> sources) {
        client = MinecraftClient.unauthenticated(proxy);
        for (BaseYggdrasilSource source : sources) {
            String root = source.getProfilesRoot();
            if (source.getType() == YggdrasilSourceType.OFFICIAL) {
                searchPageUrls.add(root + "/profiles/minecraft");
                nameLookupUrls.add(root + "/users/profiles/minecraft/");
            } else {
                searchPageUrls.add(root + "/minecraft");
                nameLookupUrls.add(root + "/minecraft/");
            }
        }
    }

    @Override
    public void findProfilesByNames(
        final String[] names,
        final ProfileLookupCallback callback
    ) {
        final Set<String> criteria = Sets.newHashSet();

        for (final String name : names) {
            if (!Strings.isNullOrEmpty(name)) {
                criteria.add(name.toLowerCase(Locale.ROOT));
            }
        }

        for (Iterator<String> iterator = this.searchPageUrls.iterator(); iterator.hasNext(); ) {
            String searchPageUrl = iterator.next();
            Map<String, NameAndId> results = findProfilesInSingleEnvByNames(
                criteria,
                searchPageUrl,
                !iterator.hasNext() ? callback : null
            );

            for (final Map.Entry<String, NameAndId> entry : results.entrySet()) {
                NameAndId result = entry.getValue();
                LOGGER.debug("Successfully looked up profile {}", result);
                criteria.remove(entry.getKey());
                callback.onProfileLookupSucceeded(result.name(), result.id());
            }
        }

        for (final String name : criteria) {
            LOGGER.debug("Couldn't find profile {}", name);
            callback.onProfileLookupFailed(
                name,
                new ProfileNotFoundException("All servers did not find the requested profile")
            );
        }
    }

    private Map<String, NameAndId> findProfilesInSingleEnvByNames(
        Set<String> criteria,
        String searchPageUrl,
        @Nullable ProfileLookupCallback callbackOnLast
    ) {
        final Set<String> removing = new HashSet<>();
        final Map<String, NameAndId> results = new HashMap<>();
        for (final List<String> request : Iterables.partition(criteria, ENTRIES_PER_PAGE)) {
            int failCount = 0;
            boolean failed;

            do {
                failed = false;

                try {
                    final NameAndId[] response = client.post(
                        HttpDiscoveryService.constantURL(searchPageUrl),
                        request,
                        NameAndId[].class
                    );
                    if (response == null) {
                        break;
                    }
                    for (NameAndId profile : response) {
                        if (profile == null || profile.id() == null || Strings.isNullOrEmpty(profile.name())) {
                            continue;
                        }
                        String name = profile.name().toLowerCase(Locale.ROOT);
                        if (request.contains(name)) {
                            results.put(name, profile);
                        }
                    }

                    try {
                        Thread.sleep(DELAY_BETWEEN_PAGES);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        LOGGER.debug("Interrupted between profile batches at {}", searchPageUrl, e);
                        return results;
                    }
                } catch (IllegalArgumentException e) {
                    LOGGER.warn("Invalid profile response from {}", searchPageUrl, e);
                } catch (final MinecraftClientException e) {
                    failCount++;

                    if (failCount == MAX_FAIL_COUNT_PER_ENV) {
                        boolean isLast = callbackOnLast != null;
                        for (final String name : request) {
                            LOGGER.debug(
                                "Couldn't find profile {} because of a server error.{}",
                                name,
                                isLast ? "" : " Trying another environment."
                            );
                            if (isLast) {
                                callbackOnLast.onProfileLookupFailed(name, e.toAuthenticationException());
                                removing.add(name);
                            }
                        }
                    } else {
                        try {
                            Thread.sleep(DELAY_BETWEEN_FAILURES);
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            LOGGER.debug("Interrupted before profile retry at {}", searchPageUrl, interrupted);
                            return results;
                        }
                        failed = true;
                    }
                }
            } while (failed);
        }
        for (String name : removing) {
            criteria.remove(name);
        }
        return results;
    }

    @Override
    public Optional<NameAndId> findProfileByName(final String name) {
        for (String nameLookupUrl : this.nameLookupUrls) {
            try {
                NameAndId profile = client.get(
                    HttpDiscoveryService.constantURL(nameLookupUrl + name.toLowerCase(Locale.ROOT)),
                    NameAndId.class
                );
                if (profile != null && profile.id() != null && name.equalsIgnoreCase(profile.name())) {
                    return Optional.of(profile);
                }
            } catch (MinecraftClientException | IllegalArgumentException e) {
                LOGGER.debug("Couldn't look up {} at {}", name, nameLookupUrl, e);
            }
        }
        LOGGER.warn("Couldn't find profile with name: {}", name);
        return Optional.empty();
    }
}
