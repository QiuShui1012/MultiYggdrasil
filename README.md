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

服务端启动时读取 `config/multiyggdrasil.ini`，修改后重启生效。首次启动时，如果只有旧文件 `config/multi-yggdrasil.ini`，模组会将其原样复制到新路径并保留旧文件；两个文件都不存在时生成默认配置。保存世界和关闭服务器时不会改写配置。

### 登录来源标识

服务器默认隐藏登录来源。管理员可在独立的 `multiyggdrasil-server.toml` 中将 `show_login_source` 设为 `true`，然后重启服务器。该选项由服务端控制，原版客户端也能看到 Tab 列表和聊天发送者名称前的标识。

| 加载器 | 配置位置 |
|:---|:---|
| Fabric | `config/multiyggdrasil-server.toml`，专用服务端启动时读取 |
| Forge | `<世界目录>/serverconfig/multiyggdrasil-server.toml`，使用 Forge 的 `SERVER` 配置 |
| NeoForge | `config/multiyggdrasil-server.toml`，同名的世界 `serverconfig` 配置优先，使用 AnvilLib 注册 `SERVER` 配置 |

标识取自本次 `hasJoined` 验证成功的配置节名。例如，使用 `[LittleSkin]` 来源登录的玩家会显示为 `[LittleSkin] example`。来源仅保存在服务端本次登录的档案记录中，普通档案查询不会产生标识。自定义 Tab 名称和原有队伍样式会保留，队伍变化时同步刷新。玩家的登录名、UUID、存档、头顶名称和消息正文保持原样。

### 客户端外置皮肤信任

需要查看外置皮肤的玩家应在自己的客户端安装本模组，在本地 `config/multiyggdrasil.ini` 中按下方模板配置可信的 `BLESSING_SKIN` 来源。客户端优先读取此文件，其次读取旧文件 `config/multi-yggdrasil.ini`。两者都不存在时使用内置的 LittleSkin 与 ElyBy；如只需原版验证，可在本地只保留 `OFFICIAL` 来源。修改后重启客户端。

客户端先执行原版验证。仅当纹理带有签名、同一来源的公钥验证通过且其 `skinDomains` 覆盖全部皮肤、披风和鞘翅纹理地址时，客户端才会额外接受这组纹理。客户端只从本地指定的 HTTPS 地址加载元数据，拒绝重定向，不采用游戏服务器提供的信任源。某一来源不可用时继续尝试其他本地来源；配置读取失败或额外验证未通过时保留原版处理结果。

NeoForge 的 Minecraft 1.21.9、1.21.10、1.21.11 分别提供独立构件，请按游戏小版本安装。各 NeoForge 构件已内嵌对应版本的 [AnvilLib Config](https://github.com/Anvil-Dev/AnvilLib)。Fabric 和 Forge 的布尔配置逻辑移植自 AnvilLib（Copyright © 2024 Gugle，见 [MIT 许可](LICENSE_AnvilLib)）。标识和外置纹理验证参考了 [Jvluoyeah 的实现](https://github.com/Jvluoyeah/MultiYggdrasil/tree/160d78f9553acad800441defbda10a29c358e7c0)。

### 认证来源模板

```ini
[SomeRandomMirror]                     # *来源名称，开启登录来源标识后向玩家显示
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


## 版本支持情况
| Minecraft     | Forge | Fabric | NeoForge |
|:--------------|:-----:|:------:|:--------:|
| 1.14.4-       |   ❌   |   ❌    |    ❌     |
| 1.14.4~1.19.4 |   ✅   |   ✅    |    ❌     |
| 1.20.1~26.2   |   ✅   |   ✅    |    ✅     |

