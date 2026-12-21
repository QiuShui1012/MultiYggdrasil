package com.qiushui1012.mod.multiyggdrasil.mixin;

import com.mojang.authlib.GameProfileRepository;
import com.mojang.authlib.minecraft.SessionService;
import com.mojang.authlib.services.MinecraftServicesDiscoveryService;
import com.qiushui1012.mod.multiyggdrasil.MultiYggdrasil;
import com.qiushui1012.mod.multiyggdrasil.auth.MultiYggdrasilAuthService;
import com.qiushui1012.mod.multiyggdrasil.source.BaseYggdrasilSource;
import net.minecraft.server.Main;
import net.minecraft.server.Services;
import net.minecraft.server.players.CachedUserNameToIdResolver;
import net.minecraft.server.players.ProfileResolver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.io.File;
import java.util.List;

@Mixin(value = Main.class, priority = 50)
abstract class PhysicalServerStartMixin {
    @Redirect(
        method = "main",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/Services;create(Lcom/mojang/authlib/services/MinecraftServicesDiscoveryService;Ljava/io/File;)Lnet/minecraft/server/Services;"
        )
    )
    private static Services createServices(MinecraftServicesDiscoveryService discovery, File directory) {
        List<BaseYggdrasilSource> sources = MultiYggdrasil.SERVERS_CONFIG.sources();
        if (sources.isEmpty()) {
            return Services.create(discovery, directory);
        }
        MultiYggdrasilAuthService auth = new MultiYggdrasilAuthService(discovery, sources);
        SessionService session = auth.createMinecraftSessionService();
        GameProfileRepository profiles = auth.createProfileRepository();
        CachedUserNameToIdResolver names = new CachedUserNameToIdResolver(profiles, new File(directory, "usercache.json"));
        return new Services(session, auth.getServicesKeySet(), profiles, names, new ProfileResolver.Cached(session, names));
    }
}
