package com.minecraftwork.serverinfo.util;

import com.minecraftwork.serverinfo.ServerInfoPlugin;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 多语言支持(方案 B):{@code lang.yml} 分 {@code zh_cn} / {@code en_us} 两段,
 * 玩家用 {@code /server lang <zh|en|both>} 自己切换,选择存在 {@code player-lang.yml}。
 *
 * <p><b>词典的键沿用代码里的中文原文</b>,不另造 key。这样:</p>
 * <ul>
 *   <li>不用改任何调用点就能覆盖绝大多数文本(见 {@link #translate(String)})</li>
 *   <li>不会因为编造 key 而误伤命令名 / 配置路径 / PDC 键</li>
 *   <li>翻译缺失时自动回退中文,不会出现空白或报错</li>
 * </ul>
 *
 * <p>显示模式:</p>
 * <ul>
 *   <li>{@code zh_cn} —— 只显示中文</li>
 *   <li>{@code en_us} —— 只显示英文(缺翻译则回退中文)</li>
 *   <li>{@code bilingual} —— {@code English / 中文}</li>
 * </ul>
 */
public final class Lang {

    public static final String ZH = "zh_cn";
    public static final String EN = "en_us";
    public static final String BILINGUAL = "bilingual";

    private static Lang instance;

    private final ServerInfoPlugin plugin;
    private final File playerFile;

    /** 中文原文 -> 英文。 */
    private final Map<String, String> en = new HashMap<>();

    /** 中文原文 -> 中文(允许服务器改写措辞,通常为空)。 */
    private final Map<String, String> zh = new HashMap<>();

    /** UUID -> 语言。 */
    private final Map<String, String> playerLang = new HashMap<>();

    private String defaultMode = BILINGUAL;

    public Lang(ServerInfoPlugin plugin) {
        this.plugin = plugin;
        this.playerFile = new File(plugin.getDataFolder(), "player-lang.yml");
        instance = this;
    }

    public static Lang instance() {
        return instance;
    }

    /* ------------------------------------------------------------------ 载入 */

    public void load() {
        en.clear();
        zh.clear();
        playerLang.clear();

        // 1) jar 内置词典
        try (InputStream stream = plugin.getResource("lang.yml")) {
            if (stream != null) {
                YamlConfiguration bundled = YamlConfiguration.loadConfiguration(
                        new InputStreamReader(stream, StandardCharsets.UTF_8));
                readInto(en, bundled.getConfigurationSection(EN));
                readInto(zh, bundled.getConfigurationSection(ZH));
            }
        } catch (Throwable throwable) {
            plugin.getLogger().warning("读取内置 lang.yml 失败: " + throwable);
        }

        // 2) 数据目录的 lang.yml 覆盖(方便服务器自己改词)
        File override = new File(plugin.getDataFolder(), "lang.yml");
        if (override.exists()) {
            YamlConfiguration custom = YamlConfiguration.loadConfiguration(override);
            readInto(en, custom.getConfigurationSection(EN));
            readInto(zh, custom.getConfigurationSection(ZH));
        }

        defaultMode = normalise(plugin.getConfig().getString("language.default", BILINGUAL));

        YamlConfiguration players = YamlConfiguration.loadConfiguration(playerFile);
        ConfigurationSection section = players.getConfigurationSection("players");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                playerLang.put(key, normalise(section.getString(key, ZH)));
            }
        }

        plugin.getLogger().info("语言词典已载入:en_us " + en.size() + " 条,默认模式 " + defaultMode);
    }

    private static void readInto(Map<String, String> target, ConfigurationSection section) {
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            String value = section.getString(key);
            if (value != null && !value.isEmpty()) {
                target.put(key, value);
            }
        }
    }

    public void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<String, String> entry : playerLang.entrySet()) {
            yaml.set("players." + entry.getKey(), entry.getValue());
        }
        try {
            yaml.save(playerFile);
        } catch (IOException exception) {
            plugin.getLogger().warning("保存 player-lang.yml 失败: " + exception);
        }
    }

    /* ------------------------------------------------------------------ 玩家选择 */

    public String normalise(String raw) {
        if (raw == null) {
            return defaultMode;
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "zh", "zh_cn", "cn", "chinese", "中文", "简体" -> ZH;
            case "en", "en_us", "english", "英文" -> EN;
            case "both", "bilingual", "all", "双语" -> BILINGUAL;
            default -> defaultMode;
        };
    }

    public String defaultMode() {
        return defaultMode;
    }

    /**
     * 取某个发送者的语言。
     *
     * <p><b>回退规则</b>(按顺序):</p>
     * <ol>
     *   <li>是玩家且选过 → 用玩家自己的选择</li>
     *   <li>是玩家但没选过 → 用 {@code language.default}</li>
     *   <li>{@code who == null}、控制台、后台任务、命令方块 → 用 {@code language.default}</li>
     * </ol>
     *
     * <p>所以后台/控制台场景永远不会 NPE,也不会拿到 null 语言。</p>
     */
    public String languageOf(CommandSender who) {
        if (who instanceof Player player) {
            String chosen = playerLang.get(player.getUniqueId().toString());
            if (chosen != null) {
                return chosen;
            }
        }
        return defaultMode;
    }

    /** 玩家切换语言;传 null 直接忽略,不会报错。 */
    public void setLanguage(Player player, String mode) {
        if (player == null) {
            return;
        }
        playerLang.put(player.getUniqueId().toString(), normalise(mode));
        save();
    }

    /* ------------------------------------------------------------------ 翻译 */

    /** 带 sender 的翻译:按这名玩家的选择渲染。{@code who} 可以是 null / 控制台。 */
    public String get(CommandSender who, String zhText) {
        return render(languageOf(who), zhText, null);
    }

    /** 按服务器默认模式渲染(没有 sender 的场合,比如静态工具、后台任务)。 */
    public String get(String zhText) {
        return render(defaultMode, zhText, null);
    }

    /**
     * 带占位符的翻译。模板里用 {@code {}} 表示插入点,按顺序填入 {@code args}。
     *
     * <pre>
     *   // lang.yml
     *   "&6有 &f{} &6个待处理请求。": "&6You have &f{} &6pending requests."
     *   // 代码
     *   Text.color(player, "&6有 &f{} &6个待处理请求。", pending);
     * </pre>
     *
     * <p>英文与中文分别填充,所以双语模式不会出现参数被吃掉的问题。</p>
     */
    public String get(CommandSender who, String zhText, Object... args) {
        return render(languageOf(who), zhText, args);
    }

    /** 没有 sender 时的带占位符版本。 */
    public String get(String zhText, Object... args) {
        return render(defaultMode, zhText, args);
    }

    /** 批量翻译;{@code lines} 或 {@code who} 为 null 都会安全回退。 */
    public List<String> get(CommandSender who, List<String> lines) {
        if (lines == null || lines.isEmpty()) {
            return new ArrayList<>();
        }
        String mode = languageOf(who);
        List<String> out = new ArrayList<>(lines.size());
        for (String line : lines) {
            out.add(render(mode, line, null));
        }
        return out;
    }

    /** 静态入口:给 {@link Text} 这类没有 sender 的工具用。 */
    public static String translate(String zhText) {
        if (instance == null || zhText == null || zhText.isEmpty()) {
            return zhText;
        }
        return instance.get(zhText);
    }

    /** 静态入口 + 指定发送者,给需要按玩家渲染但拿不到 plugin 的地方用。 */
    public static String translate(CommandSender who, String zhText, Object... args) {
        if (instance == null || zhText == null || zhText.isEmpty()) {
            return zhText;
        }
        return instance.get(who, zhText, args);
    }

    /** 静态入口 + 占位符,按服务器默认语言(没有 sender 的工具类用)。 */
    public static String translate(String zhText, Object... args) {
        if (instance == null || zhText == null || zhText.isEmpty()) {
            return zhText;
        }
        return instance.get(zhText, args);
    }

    private String render(String mode, String zhText, Object[] args) {
        if (zhText == null || zhText.isEmpty()) {
            return zhText;
        }
        // 颜色码不参与查表:&7右键打开 与 右键打开 视为同一条
        String prefix = leadingColorCodes(zhText);
        String plain = zhText.substring(prefix.length());
        if (plain.isEmpty()) {
            return zhText;
        }
        Object[] filled = localiseArgs(mode, args);
        String chinese = fill(zh.getOrDefault(plain, plain), filled);
        String english = en.get(plain);
        english = english == null ? chinese : fill(english, filled);
        String body = switch (mode) {
            case EN -> english;
            case ZH -> chinese;
            default -> english.equals(chinese) ? chinese : english + " / " + chinese;
        };
        return prefix + body;
    }

    /**
     * 把 {@code {}} 的参数本身也过一遍词典。
     *
     * <p>很多实参是代码算出来的中文短词:{@code PlayerInfo.facing()} 的「南」、
     * {@code gameMode()} 的「生存」、{@code ShopCatalog} 的分类名……它们不经过
     * 整句查表,只作为参数塞进模板。这里统一翻一次,省得给每个调用点都套
     * {@code lang().get(...)}。</p>
     *
     * <p>不含中日韩字符的参数直接原样返回,不查表;已经是英文的实参查不到表,
     * 也就原样保留,不会翻两遍。</p>
     */
    private Object[] localiseArgs(String mode, Object[] args) {
        if (args == null || args.length == 0) {
            return args;
        }
        Object[] out = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            Object arg = args[i];
            if (arg instanceof CharSequence text && hasChinese(text)) {
                out[i] = render(mode, text.toString(), null);
            } else {
                out[i] = arg;
            }
        }
        return out;
    }

    private static boolean hasChinese(CharSequence text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '\u4e00' && c <= '\u9fff') {
                return true;
            }
        }
        return false;
    }

    /** 把 {@code {}} 依次替换成 {@code args};没有占位符或没有参数时原样返回。 */
    private static String fill(String body, Object[] args) {
        if (body == null || body.isEmpty() || args == null || args.length == 0
                || body.indexOf("{}") < 0) {
            return body;
        }
        StringBuilder out = new StringBuilder(body.length() + 24);
        int index = 0;
        int used = 0;
        int length = body.length();
        while (index < length) {
            if (index + 1 < length && body.charAt(index) == '{' && body.charAt(index + 1) == '}') {
                if (used < args.length) {
                    out.append(args[used] == null ? "" : args[used]);
                    used++;
                }
                index += 2;
                continue;
            }
            out.append(body.charAt(index));
            index++;
        }
        return out.toString();
    }

    /** 取开头连续的颜色码,例如 {@code &7} / {@code &c&l}。 */
    private static String leadingColorCodes(String text) {
        int index = 0;
        while (index + 1 < text.length()) {
            char first = text.charAt(index);
            if (first != '&' && first != '\u00A7') {
                break;
            }
            char code = Character.toLowerCase(text.charAt(index + 1));
            if ("0123456789abcdefklmnor".indexOf(code) < 0) {
                break;
            }
            index += 2;
        }
        return text.substring(0, index);
    }
}
