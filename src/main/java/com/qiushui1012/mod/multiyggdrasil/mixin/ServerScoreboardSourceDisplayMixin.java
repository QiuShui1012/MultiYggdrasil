package com.qiushui1012.mod.multiyggdrasil.mixin;

import com.qiushui1012.mod.multiyggdrasil.MultiYggdrasilPlatform;
import com.qiushui1012.mod.multiyggdrasil.display.LoginSourceDisplay;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.world.scores.PlayerTeam;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerScoreboard.class)
abstract class ServerScoreboardSourceDisplayMixin {
    @Shadow
    @Final
    private MinecraftServer server;

    @Inject(method = "addPlayerToTeam", at = @At("RETURN"))
    private void multiyggdrasil$joinedTeam(String name, PlayerTeam team, CallbackInfoReturnable<Boolean> callback) {
        if (callback.getReturnValueZ() && MultiYggdrasilPlatform.showLoginSource()) {
            LoginSourceDisplay.refreshTab(server, name);
        }
    }

    @Inject(method = "removePlayerFromTeam", at = @At("RETURN"))
    private void multiyggdrasil$leftTeam(String name, PlayerTeam team, CallbackInfo callback) {
        if (MultiYggdrasilPlatform.showLoginSource()) {
            LoginSourceDisplay.refreshTab(server, name);
        }
    }

    @Inject(method = {"onTeamChanged", "onTeamRemoved"}, at = @At("RETURN"))
    private void multiyggdrasil$refreshTeam(PlayerTeam team, CallbackInfo callback) {
        if (MultiYggdrasilPlatform.showLoginSource()) {
            for (String name : team.getPlayers()) {
                LoginSourceDisplay.refreshTab(server, name);
            }
        }
    }
}
