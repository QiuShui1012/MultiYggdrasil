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

## 登录来源标识

专用服务器默认隐藏登录来源。将独立服务端配置中的 `show_login_source` 设为 `true` 后，玩家会在 Tab 列表和聊天发送者名称前看到 `[LittleSkin]` 等标识。观看者无需安装模组。

| 加载器 | 服务端配置位置 | 生效方式 |
|:---|:---|:---|
| Fabric | `config/multiyggdrasil-server.toml` | 服务端启动时读取，通过原版玩家列表和聊天包同步显示结果。 |
| Forge | `<世界目录>/serverconfig/multiyggdrasil-server.toml` | 使用 `SERVER` 配置，加载器重载后刷新在线玩家列表。 |
| NeoForge 26.3.0.100 及以上 | `config/multiyggdrasil-synced.toml`，世界目录中的 `syncedconfig` 同名文件优先 | 使用内嵌 AnvilLib Config 的 `SYNCED` 配置，加载器重载后刷新在线玩家列表。 |

服务端只为本次通过 `hasJoined` 验证的玩家记录来源。标识取自配置节名，支持中文，请避免在节名中填写私密信息。标识保留自定义 Tab 名称和队伍样式，队伍变化会更新列表。玩家 UUID、登录名、头顶名称、存档和签名聊天正文保持原样。

Authlib 10 接口接入、来源显示和客户端皮肤信任参考 [Jvluoyeah/MultiYggdrasil](https://github.com/Jvluoyeah/MultiYggdrasil/tree/160d78f9553acad800441defbda10a29c358e7c0)。Fabric、Forge 的服务端布尔配置移植自 [AnvilLib 的配置模块](https://github.com/Anvil-Dev/AnvilLib/tree/releases/26.3/module.config)，Copyright (c) 2024 Gugle，遵循 [MIT 许可证](LICENSE_AnvilLib)。

## 客户端外置皮肤

观看者安装模组后，客户端会在原版未验证出可用纹理时检查本地 `config/multiyggdrasil.ini` 中的 `BLESSING_SKIN` 来源。新文件缺失时读取旧文件 `config/multi-yggdrasil.ini`；两者都缺失时使用内置的 LittleSkin 和 ElyBy。只配置 `OFFICIAL` 即可关闭外置纹理信任。修改后重启客户端。

客户端只从本地指定的 HTTPS 地址读取元数据，拒绝重定向。皮肤、披风和鞘翅的纹理地址必须全部符合签名方的 `skinDomains`，未签名、校验失败或无法加载元数据时沿用原版结果。服务器无法下发额外信任源。

## 配置

专用服务器启动时读取 `config/multiyggdrasil.ini`，修改后重启生效。新文件不存在时，模组会原样复制旧文件 `config/multi-yggdrasil.ini` 并保留原件。两个文件都不存在时才生成默认模板。读取失败时仅在内存中使用默认配置，保存世界和关闭服务器时不会改写认证源文件。

Authlib 10 的会话与档案查询直接使用配置的主机地址或 `apiRoot`。服务端在后台从各 `BLESSING_SKIN` 来源的 HTTPS 地址读取公钥和 `skinDomains`，最多同时请求 4 个站点，网络错误时每站最多尝试 5 次。启动和登录无需等待元数据。只有在同一站点的公钥验证签名且所有纹理地址均符合该站点的域名规则时，服务端才信任外置纹理。玩家证书始终由官方密钥验证。

一个模板：
```ini
# 该配置路径位于 config/multiyggdrasil.ini
[SomeRandomMirror]                     # *来源名称，开启标识后对玩家可见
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

| authlib       | Minecraft     | authHost | accountsHost | sessionHost | servicesHost | profilesHost |
|:--------------|:--------------|:--------:|:------------:|:-----------:|:------------:|:------------:|
| 1.5.25~1.6.25 | 1.14.4~1.16.3 |    ✅     |      ✅       |      ✅      |      ❌       |      ❌       |
| 2.1.28~4.0.43 | 1.16.4~1.20.1 |    ✅     |      ✅       |      ✅      |      ✅       |      ❌       |
| 5.0.47        | 1.20.2        |    ❌     |      ✅       |      ✅      |      ✅       |      ❌       |
| 6.0.52~6.0.58 | 1.20.3~1.21.8 |    ❌     |      ❌       |      ✅      |      ✅       |      ❌       |
| 7.0.61~9.0.75 | 1.21.9~26.2   |    ❌     |      ❌       |      ✅      |      ✅       |      ✅       |
| 10.0.77       | 26.3          |    ❌     |      ❌       |      ✅      |      ✅       |      ✅       |


## 版本支持情况
| Minecraft     | Forge | Fabric | NeoForge |
|:--------------|:-----:|:------:|:--------:|
| 1.14.4-       |   ❌   |   ❌    |    ❌     |
| 1.14.4~1.19.4 |   ✅   |   ✅    |    ❌     |
| 1.20.1~26.3   |   ✅   |   ✅    |    ✅     |

