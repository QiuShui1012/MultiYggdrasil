<div align="center">

# MultiYggdrasil

[![GitHub Release](https://img.shields.io/github/release/QiuShui1012/MultiYggdrasil.svg)](https://github.com/QiuShui1012/MultiYggdrasil/releases/)
[![Github License](https://img.shields.io/github/license/QiuShui1012/MultiYggdrasil)](https://github.com/QiuShui1012/MultiYggdrasil/blob/neoforge/LICENSE.txt)
[![QQ Group](https://img.shields.io/badge/QQ%20group-108917413-yellow)](https://qm.qq.com/q/XJGuYx9W6u)

**简体中文** | [English](README.en.md)

</div>

## 概述

MultiYggdrasil 是一个运行于 Forge | Fabric | NeoForge 的模组。  
它允许您设置多个Yggdrasil API来源，包括正版和其它外置登录。  
配置设计参考了[MultiLogin](https://github.com/CaaMoe/MultiLogin)，部分代码来自[authlib-injector](https://github.com/yushijinhun/authlib-injector/)，遵循APGL-3.0版权。  
~~缝合怪~~

## 安装

与其它大部分模组一致，仅需三步：
1. 从 [CurseForge](https://curseforge.com/minecraft/mc-mods/multiyggdrasil) | [Modrinth](https://modrinth.com/mod/multiyggdrasil/) 下载模组
2. 放入 `/mods` 文件夹
3. 启动游戏

## 配置

服务端启动时读取 `config/multiyggdrasil.ini`，修改后重启生效。首次启动时，如果只有旧文件 `config/multi-yggdrasil.toml`，模组会将其原样复制到新路径并保留旧文件；两个文件都不存在时生成默认配置。保存世界和关闭服务器时不会改写配置。

### 登录来源标识

专用服务器默认隐藏登录来源。将以下独立服务端配置中的 `show_login_source` 改为 `true`，重启后玩家即可在 Tab 列表和聊天发送者名称前看到 `[LittleSkin]` 等标识，客户端无需安装本模组。

- Fabric：`config/multiyggdrasil-server.toml`，服务端通过原版玩家列表和聊天包同步显示结果。
- Forge：`<世界目录>/serverconfig/multiyggdrasil-server.toml`，由 Forge 加载和同步 `SERVER` 配置。

标识取自本次 `hasJoined` 认证成功的配置节名称，可使用中文。玩家的 UUID、登录名、头顶名称、队伍及消息正文保持原样。服务端只在本地记录认证来源，普通档案查询和外部提供的同名属性不会产生标识。

登录标识参考 [Jvluoyeah/MultiYggdrasil](https://github.com/Jvluoyeah/MultiYggdrasil/tree/160d78f9553acad800441defbda10a29c358e7c0)。服务端布尔配置移植自 [AnvilLib](https://github.com/Anvil-Dev/AnvilLib/tree/releases/26.3/module.config)，Copyright (c) 2024 Gugle，适用 [MIT 许可](LICENSE_AnvilLib)。

### 客户端外置皮肤

观看者在客户端安装模组，并在本机 `config/multiyggdrasil.ini` 中按下方格式配置可信的 `BLESSING_SKIN` 节。新旧配置都不存在时使用内置的 LittleSkin 和 ElyBy；配置读取失败时停用额外信任。修改后重启客户端。

原版安全纹理校验未通过时，客户端才会在皮肤加载线程读取本地来源的 HTTPS 元数据，并拒绝重定向。纹理必须带有有效签名，且所有纹理地址都必须属于同一签名源声明的 `skinDomains`。服务器下发的属性无法增加可信来源。该功能参考 [Jvluoyeah 的客户端实现](https://github.com/Jvluoyeah/MultiYggdrasil/blob/160d78f9553acad800441defbda10a29c358e7c0/src/main/java/com/qiushui1012/mod/multiyggdrasil/client/ClientTextureTrust.java)。

### 认证源

```ini
[SomeRandomMirror]                     # *来源名称，启用标识时对玩家可见
type = OFFICIAL                        # *类型，目前支持“OFFICIAL”和“BLESSING_SKIN”
authHost = https://a.random.mirror     # “OFFICIAL”类型的特定值，需求见下表
accountsHost = https://a.random.mirror # “OFFICIAL”类型的特定值，需求见下表
sessionHost = https://a.random.mirror  # “OFFICIAL”类型的特定值，需求见下表
servicesHost = https://a.random.mirror # “OFFICIAL”类型的特定值，需求见下表
profilesHost = https://a.random.mirror # “OFFICIAL”类型的特定值，需求见下表
ordinal = 0                            # *序号，决定了该来源的使用顺序

[MojangOfficial]
type = OFFICIAL                        # “OFFICIAL”类型可以没有Host属性值，此时会使用官方API
ordinal = 1

[LittleSkin]
type = BLESSING_SKIN                   # ↙ *“BLESSING_SKIN”类型的特定值
apiRoot = https://littleskin.cn/api/yggdrasil/  
ordinal = 2
```

“OFFICIAL”类型的特定值的必需与否与MC版本有关，详见下表：

| authlib       | Minecraft      | authHost | accountsHost | sessionHost | servicesHost | profilesHost |
|:--------------|:---------------|:--------:|:------------:|:-----------:|:------------:|:------------:|
| 1.5.25~1.6.25 | 1.14.4~1.16.3  |    ✅     |      ✅       |      ✅      |      ❌       |      ❌       |
| 2.1.28~4.0.43 | 1.16.4~1.20.1  |    ✅     |      ✅       |      ✅      |      ✅       |      ❌       |
| 5.0.47        | 1.20.2         |    ❌     |      ✅       |      ✅      |      ✅       |      ❌       |
| 6.0.52~6.0.58 | 1.20.3~1.21.8  |    ❌     |      ❌       |      ✅      |      ✅       |      ❌       |
| 7.0.61        | 1.21.9~1.21.11 |    ❌     |      ❌       |      ✅      |      ✅       |      ✅       |


## 版本支持情况
|   Minecraft    | Forge | Fabric | NeoForge |
|:--------------:|:-----:|:------:|:--------:|
|    1.14.4-     |   ❌   |   ❌    |    ❌     |
| 1.14.4~1.20.1  |   ✅   |   ✅    |    ❌     |
| 1.20.1~1.20.6  |   ✅   |   ✅    |    ✅     |
| 1.21.1~1.21.11 |   ❌   |   ✅    |    ✅     |

