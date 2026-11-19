package com.qiushui1012.mod.multiyggdrasil.config;

import com.google.common.collect.Lists;
import com.mojang.authlib.yggdrasil.YggdrasilEnvironment;
import com.qiushui1012.mod.multiyggdrasil.MultiYggdrasil;
import com.qiushui1012.mod.multiyggdrasil.source.BaseYggdrasilSource;
import com.qiushui1012.mod.multiyggdrasil.source.BlessingSkinYggdrasilSource;
import com.qiushui1012.mod.multiyggdrasil.source.OfficialYggdrasilSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public record YggdrasilConfig(List<BaseYggdrasilSource> sources) {
    public static final YggdrasilConfig DEFAULT = new YggdrasilConfig(Lists.newArrayList(
        new OfficialYggdrasilSource(
            "MojangOfficial",
            YggdrasilEnvironment.PROD.getEnvironment().sessionHost(),
            YggdrasilEnvironment.PROD.getEnvironment().servicesHost(),
            YggdrasilEnvironment.PROD.getEnvironment().profilesHost(),
            0
        ),
        new BlessingSkinYggdrasilSource("LittleSkin", "https://littleskin.cn/api/yggdrasil/", 1),
        new BlessingSkinYggdrasilSource("ElyBy", "https://account.ely.by/api/authlib-injector/", 2)
    ));

    public void save() {
        ConfigAgent.save(ConfigAgent.newConfigPath(), this);
    }

    public static YggdrasilConfig load() {
        Path path = ConfigAgent.resolveConfigPath();
        if (!Files.exists(path)) {
            MultiYggdrasil.LOGGER.info("Config {} does not exist. Writing default config.", path);
            ConfigAgent.save(path, DEFAULT);
        }
        return ConfigAgent.parse(path);
    }
}
