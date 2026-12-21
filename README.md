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

### 选择 NeoForge 版本

Minecraft 1.21.1 至 1.21.8 按小版本分别发布 NeoForge 模组包，请选择与游戏版本完全匹配的文件。每个包都内嵌对应版本的 [AnvilLib Config](https://repo.maven.apache.org/maven2/dev/anvilcraft/lib/)，无需单独安装。Minecraft 1.20.3 至 1.20.4 使用 1.20.4 构建，1.20.5 至 1.21 使用 1.20.6 构建。

## 配置

服务端启动时读取 `config/multiyggdrasil.ini`，修改后重启生效。首次启动时，如果只有旧文件 `config/multi-yggdrasil.ini`，模组会将其原样复制到新路径并保留旧文件；两个文件都不存在时生成默认配置。保存世界和关闭服务器时不会改写配置。

### 显示登录来源（默认关闭）

服务端管理员在独立的服务端配置中设置 `show_login_source = true`，即可让所有玩家在 Tab 列表和聊天发送者名称前看到 `[LittleSkin]` 等标识。标识取自本次通过 `hasJoined` 验证的配置节名称，支持中文。请勿在节名中填写私密信息。客户端无需安装模组。

- Fabric：修改 `config/multiyggdrasil-server.toml` 后重启服务器。
- Forge、NeoForge：在世界目录下的 `serverconfig/multiyggdrasil-server.toml` 设置该项，加载器重载 `SERVER` 配置后刷新在线玩家列表。支持全局服务端配置的 NeoForge 版本也可使用 `config/multiyggdrasil-server.toml`。

服务端保留自定义 Tab 名称和队伍样式，队伍变化时同步刷新列表。标识不影响玩家名、UUID、存档、头顶名称或签名消息正文。服务端只在内存中记录认证结果，忽略外来同名属性，普通档案查询不产生标识。

登录来源标识参考 [Jvluoyeah/MultiYggdrasil](https://github.com/Jvluoyeah/MultiYggdrasil/tree/160d78f9553acad800441defbda10a29c358e7c0)。Fabric、Forge 和 NeoForge 1.20.3 至 1.21 移植了 [AnvilLib 配置模块](https://github.com/Anvil-Dev/AnvilLib/tree/releases/26.3/module.config) 所需的布尔配置功能。Copyright (c) 2024 Gugle，遵循 [MIT 许可证](LICENSE_AnvilLib)。

### 客户端外置皮肤信任

希望显示外置皮肤、披风或鞘翅的玩家需要在自己的客户端安装模组，在本地 `config/multiyggdrasil.ini` 中设置可信的 `BLESSING_SKIN` 来源并重启客户端。每个来源都需要 `type`、`ordinal` 和 HTTPS `apiRoot`。客户端优先读取此文件，其次读取旧文件 `config/multi-yggdrasil.ini`；两者都不存在时采用 LittleSkin 和 ElyBy。只配置 `OFFICIAL` 可关闭额外信任。

首次验证外置纹理时，客户端在后台获取本地配置所列站点的 HTTPS 元数据，拒绝重定向。只有同一来源的公钥能验证原始纹理签名，且全部纹理地址都在该来源的 `skinDomains` 中时，客户端才将其视为可信。服务器不能指定客户端的信任列表；元数据失效、签名缺失或无效时，客户端保留原版处理方式。

该功能参考 [Jvluoyeah 的客户端纹理验证逻辑](https://github.com/Jvluoyeah/MultiYggdrasil/blob/160d78f9553acad800441defbda10a29c358e7c0/src/main/java/com/qiushui1012/mod/multiyggdrasil/client/ClientTextureTrust.java)。

### 认证源

```ini
[SomeRandomMirror]                     # *认证源名称，开启来源标识后向玩家显示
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
| Minecraft     | Forge | Fabric | NeoForge |
|:--------------|:-----:|:------:|:--------:|
| 1.14.4-       |   ❌   |   ❌    |    ❌     |
| 1.14.4~1.19.4 |   ✅   |   ✅    |    ❌     |
| 1.20.1~26.1   |   ✅   |   ✅    |    ✅     |

