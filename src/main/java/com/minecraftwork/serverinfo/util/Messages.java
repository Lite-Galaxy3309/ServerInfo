package com.minecraftwork.serverinfo.util;

import com.minecraftwork.serverinfo.ServerInfoPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.CommandSender;

import java.util.HashMap;
import java.util.Map;

/**
 * 文本与颜色处理。
 *
 * <p>消息文本从 config.yml 的 {@code messages} 段读取,读取失败时回退到内置默认值。
 * 颜色使用 {@code &} 传统代码,同时支持 {@code &#RRGGBB} 十六进制颜色。</p>
 *
 * <p>所有面向玩家的文本都会先交给 {@link Lang} 翻译:词典的键就是这里的中文原文,
 * 所以旧调用点不用改也能显示对应语言。</p>
 */
public final class Messages {

    private static final LegacyComponentSerializer SERIALIZER = LegacyComponentSerializer.builder()
            .character('&')
            .hexColors()
            .useUnusualXRepeatedCharacterHexFormat()
            .build();

    private final ServerInfoPlugin plugin;
    private final Map<String, String> defaults = new HashMap<>();

    public Messages(ServerInfoPlugin plugin) {
        this.plugin = plugin;
        defaults.put("messages.header", "&8&m------------&r &b{title} &8&m------------");
        defaults.put("messages.footer", "&8&m----------------------------------------");
        defaults.put("messages.line-format", "&7{key} &8» &f{value}");
        defaults.put("messages.prefix", "&8[&bServerInfo&8] &r");
        defaults.put("messages.no-permission", "&c你没有权限查看该信息。");
        defaults.put("messages.unknown-subcommand", "&c未知子指令 &f{input}&8,输入 &f/server help &8查看帮助。");
        defaults.put("messages.reloaded", "&a配置已重新加载。");
        defaults.put("messages.player-only", "&c该功能只能由玩家使用。");
        defaults.put("messages.gui-disabled", "&c箱子菜单已在配置中关闭。");
        defaults.put("messages.world-not-found", "&c找不到名为 &f{world} &c的世界。");
        defaults.put("messages.player-not-found", "&c找不到玩家 &f{player}&c。");
    }

    /** 读取原始文本(不含前缀)。 */
    public String raw(String path) {
        String value = plugin.getConfig().getString(path);
        if (value == null || value.isEmpty()) {
            value = defaults.getOrDefault(path, "");
        }
        return value;
    }

    /** 读取文本并替换 {@code {key}} 占位符。 */
    public String format(String path, Object... placeholders) {
        return substitute(raw(path), placeholders);
    }

    /** 读取文本,先按 {@code who} 的语言翻译模板,再替换 {@code {key}} 占位符。 */
    public String format(CommandSender who, String path, Object... placeholders) {
        return substitute(Lang.translate(who, raw(path)), placeholders);
    }

    /**
     * 把 {@code {key}} 占位符替换成 {@code placeholders} 里的成对参数。
     *
     * <p>抽出来是为了让 {@link #format(String, Object...)} 和
     * {@link #format(CommandSender, String, Object...)} 复用同一段替换逻辑。</p>
     */
    public String substitute(String text, Object... placeholders) {
        String result = text == null ? "" : text;
        for (int i = 0; i + 1 < placeholders.length; i += 2) {
            result = result.replace("{" + placeholders[i] + "}", String.valueOf(placeholders[i + 1]));
        }
        return result;
    }

    /** 按 who 的语言翻译;who 为 null 时用服务器默认语言。 */
    public String translated(CommandSender who, String text, Object... args) {
        return Lang.translate(who, text, args);
    }

    public Component component(CommandSender who, String text, Object... args) {
        return SERIALIZER.deserialize(text == null ? "" : Lang.translate(who, text, args));
    }

    public Component component(String text) {
        return component(null, text);
    }

    public void send(CommandSender target, String text) {
        target.sendMessage(component(target, text));
    }

    /**
     * 读配置模板 → 先按 target 翻译模板 → 再替换 {name} 占位符 → 拼前缀发出。
     *
     * <p>顺序很重要:先替换再翻译的话,键里会混进世界名/玩家名,永远查不到。</p>
     */
    public void sendPrefixed(CommandSender target, String path, Object... placeholders) {
        String template = Lang.translate(target, raw(path));
        target.sendMessage(component(raw("messages.prefix") + substitute(template, placeholders)));
    }
}
