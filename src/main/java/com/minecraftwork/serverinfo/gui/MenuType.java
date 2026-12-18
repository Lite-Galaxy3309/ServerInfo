package com.minecraftwork.serverinfo.gui;

/**
 * 箱子菜单的层级定义。
 *
 * <p>一级 {@link #MAIN} 是总入口;二级为分类列表/详情卡片;三级为具体条目
 * (某个世界、某名玩家、某个插件、某块磁盘)的详情页。{@link #parent()} 描述
 * 返回按钮的跳转目标,从而形成 "主菜单 → 分类 → 条目" 的多级结构。</p>
 */
public enum MenuType {

    MAIN(null, "main"),
    OVERVIEW(MAIN, "overview"),
    TPS(MAIN, "tps"),
    MEMORY(MAIN, "memory"),
    HARDWARE(MAIN, "hardware"),
    DISK(HARDWARE, "disk"),
    WORLDS(MAIN, "worlds"),
    WORLD(WORLDS, "world"),
    PLAYERS(MAIN, "players"),
    PLAYER(PLAYERS, "player"),
    PLUGINS(MAIN, "plugins"),
    PLUGIN(PLUGINS, "plugin"),
    UPTIME(MAIN, "uptime"),
    INFO(MAIN, "info");

    private final MenuType parent;
    private final String titleKey;

    MenuType(MenuType parent, String titleKey) {
        this.parent = parent;
        this.titleKey = titleKey;
    }

    public MenuType parent() {
        return parent;
    }

    /** config.yml 中 gui.titles 下的键名。 */
    public String titleKey() {
        return titleKey;
    }

    /** 三级详情页需要额外参数(世界名、玩家名、插件名、磁盘名)。 */
    public boolean needsContext() {
        return this == DISK || this == WORLD || this == PLAYER || this == PLUGIN;
    }

    /** 按名称或配置键查找可直接打开的分类菜单,找不到返回 null。 */
    public static MenuType byName(String name) {
        if (name == null) {
            return null;
        }
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        for (MenuType type : values()) {
            if (type.needsContext()) {
                continue;
            }
            if (type.name().equalsIgnoreCase(lower) || type.titleKey.equals(lower)) {
                return type;
            }
        }
        return switch (lower) {
            case "status", "st" -> OVERVIEW;
            case "tick" -> TPS;
            case "mem", "ram", "jvm" -> MEMORY;
            case "hw", "sys", "system", "cpu" -> HARDWARE;
            case "world", "chunk", "chunks" -> WORLDS;
            case "player", "list", "online" -> PLAYERS;
            case "plugin", "pl" -> PLUGINS;
            case "up", "runtime" -> UPTIME;
            case "about", "version", "ver" -> INFO;
            default -> null;
        };
    }
}
