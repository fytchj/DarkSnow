package io.fytchj.darksnow.core;

import io.fytchj.darksnow.api.DarkSnowApi;
import io.fytchj.darksnow.core.abilities.AbilityListener;
import io.fytchj.darksnow.core.abilities.AbilityManager;
import io.fytchj.darksnow.core.actions.ActionExecutor;
import io.fytchj.darksnow.core.bench.BenchmarkService;
import io.fytchj.darksnow.core.blocks.BlockListener;
import io.fytchj.darksnow.core.blocks.BlockRegistry;
import io.fytchj.darksnow.core.command.DarkCommand;
import io.fytchj.darksnow.core.config.DarkConfig;
import io.fytchj.darksnow.core.config.PluginFiles;
import io.fytchj.darksnow.core.furniture.FurnitureListener;
import io.fytchj.darksnow.core.furniture.FurnitureRegistry;
import io.fytchj.darksnow.core.glyphs.GlyphRegistry;
import io.fytchj.darksnow.core.gui.GuiListener;
import io.fytchj.darksnow.core.gui.GuiService;
import io.fytchj.darksnow.core.hooks.ModelEngineHook;
import io.fytchj.darksnow.core.hooks.MythicMobsHook;
import io.fytchj.darksnow.core.hooks.PapiHook;
import io.fytchj.darksnow.core.items.ItemRegistry;
import io.fytchj.darksnow.core.lang.Lang;
import io.fytchj.darksnow.core.license.LicenseCheckService;
import io.fytchj.darksnow.core.listener.ItemListener;
import io.fytchj.darksnow.core.listener.ResourcePackListener;
import io.fytchj.darksnow.core.pack.ResourcePackService;
import io.fytchj.darksnow.core.recipes.RecipeService;
import io.fytchj.darksnow.core.script.builtins.Builtins;
import io.fytchj.darksnow.core.script.denizen.DenizenEventBridge;
import io.fytchj.darksnow.core.script.effects.EffectScheduler;
import io.fytchj.darksnow.core.script.runtime.ScriptEngine;
import io.fytchj.darksnow.core.script.runtime.ScriptRegistry;
import io.fytchj.darksnow.core.script.runtime.ScriptScheduler;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;

/**
 * Server-side implementation of the DarkSnow API.
 *
 * <p>Owns every subsystem (items, scripts, abilities, resource pack, commands)
 * and is created once by the plugin module.</p>
 */
public final class DarkSnowCore implements DarkSnowApi {

    private final Plugin plugin;

    private DarkConfig config;
    private Lang lang;
    private PapiHook papi;
    private ModelEngineHook modelEngine;
    private MythicMobsHook mythicMobs;
    private ItemRegistry items;
    private GlyphRegistry glyphs;
    private BlockRegistry blocks;
    private FurnitureRegistry furniture;
    private GuiService guis;
    private ActionExecutor actions;
    private RecipeService recipes;
    private ResourcePackService resourcePack;
    private LicenseCheckService licenseCheck;

    private ScriptRegistry scripts;
    private ScriptScheduler scheduler;
    private ScriptEngine engine;
    private Builtins builtins;
    private EffectScheduler effects;
    private AbilityManager abilities;
    private BenchmarkService benchmark;

    private boolean enabled;
    private boolean commandRegistered;
    private boolean listenersRegistered;

    public DarkSnowCore(Plugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
    }

    public void enable() {
        if (enabled) {
            return;
        }

        PluginFiles.ensureLayout(plugin);

        papi = new PapiHook();
        papi.enable(plugin);
        modelEngine = new ModelEngineHook();
        modelEngine.enable(plugin);
        mythicMobs = new MythicMobsHook();
        mythicMobs.enable(plugin);

        scheduler = new ScriptScheduler(plugin);
        scripts = new ScriptRegistry(plugin);
        effects = new EffectScheduler(plugin);
        builtins = new Builtins(plugin, effects, () -> items, () -> blocks, () -> furniture,
                () -> guis, papi, modelEngine, mythicMobs);
        engine = new ScriptEngine(plugin, scripts, scheduler, builtins);
        builtins.attachEngine(engine);
        actions = new ActionExecutor(plugin, this);
        abilities = new AbilityManager(plugin, this);
        benchmark = new BenchmarkService(plugin, engine);
        licenseCheck = new LicenseCheckService(plugin);

        loadContent(false);
        scheduler.start();
        effects.start();
        registerCommand();
        registerListeners();
        licenseCheck.checkAsync();

        enabled = true;
    }

    /**
     * Reloads config, language, scripts, items and rebuilds the resource pack.
     */
    public void reload() {
        plugin.reloadConfig();
        loadContent(true);
        if (licenseCheck != null) {
            licenseCheck.checkAsync();
        }
    }

    private void loadContent(boolean asyncPack) {
        config = new DarkConfig(plugin);
        lang = Lang.load(plugin, config.language());
        engine.setTimeoutMs(config.scriptTimeoutMs());
        papi.enable(plugin);

        if (scripts == null) {
            scripts = new ScriptRegistry(plugin);
        }
        scripts.reload();

        if (glyphs == null) {
            glyphs = new GlyphRegistry(plugin);
        }
        glyphs.reload();

        if (items == null) {
            items = new ItemRegistry(plugin, papi);
        }
        items.reload();

        if (blocks == null) {
            blocks = new BlockRegistry(plugin, papi);
        }
        blocks.reload(items);

        if (furniture == null) {
            furniture = new FurnitureRegistry(plugin, papi);
        }
        furniture.reload(items, blocks);

        if (recipes == null) {
            recipes = new RecipeService(plugin);
        }
        recipes.reload(items);

        if (guis == null) {
            guis = new GuiService(plugin, items, blocks, furniture, papi);
        }
        guis.reload();

        if (resourcePack == null) {
            resourcePack = new ResourcePackService(plugin, config, items, blocks, furniture, glyphs);
        } else {
            resourcePack.updateConfig(config);
        }

        if (asyncPack) {
            resourcePack.reloadAsync(false, result -> {
                if (result.built()) {
                    resourcePack.resendAll();
                    plugin.getLogger().info("Resource pack updated in background");
                }
            });
        } else {
            boolean packChanged = resourcePack.reload(false);
            if (packChanged) {
                resourcePack.resendAll();
            }
        }
    }

    private void registerCommand() {
        if (commandRegistered) {
            return;
        }
        PluginCommand command = plugin.getServer().getPluginCommand("ds");
        if (command == null) {
            plugin.getLogger().severe("Command 'ds' is missing from plugin.yml");
            return;
        }
        DarkCommand executor = new DarkCommand(plugin, this);
        command.setExecutor(executor);
        command.setTabCompleter(executor);
        commandRegistered = true;
    }

    private void registerListeners() {
        if (listenersRegistered) {
            return;
        }
        PluginManager manager = plugin.getServer().getPluginManager();
        manager.registerEvents(new ItemListener(this), plugin);
        manager.registerEvents(new ResourcePackListener(plugin, this), plugin);
        manager.registerEvents(new AbilityListener(this), plugin);
        manager.registerEvents(new DenizenEventBridge(this), plugin);
        manager.registerEvents(new BlockListener(this), plugin);
        manager.registerEvents(new FurnitureListener(this), plugin);
        manager.registerEvents(new GuiListener(this), plugin);
        listenersRegistered = true;
    }

    public void disable() {
        if (!enabled) {
            return;
        }

        if (scheduler != null) {
            scheduler.stop();
        }
        if (effects != null) {
            effects.stop();
        }
        if (abilities != null) {
            abilities.clearAll();
        }
        if (recipes != null) {
            recipes.unregisterAll();
        }
        if (resourcePack != null) {
            resourcePack.close();
        }
        if (builtins != null) {
            builtins.saveGlobals();
        }
        enabled = false;
    }

    public Plugin plugin() {
        return plugin;
    }

    public DarkConfig config() {
        return config;
    }

    public Lang lang() {
        return lang;
    }

    public ItemRegistry items() {
        return items;
    }

    public GlyphRegistry glyphs() {
        return glyphs;
    }

    public BlockRegistry blocks() {
        return blocks;
    }

    public FurnitureRegistry furniture() {
        return furniture;
    }

    public GuiService guis() {
        return guis;
    }

    public ActionExecutor actions() {
        return actions;
    }

    /**
     * Creates any custom item by id: regular item, custom block item or
     * furniture item. Throws {@link IllegalArgumentException} if unknown.
     */
    public ItemStack createAnyItem(String id, Player player) {
        String key = id == null ? "" : id.toLowerCase(Locale.ROOT);
        if (items != null && items.get(key).isPresent()) {
            return items.create(key, player);
        }
        if (blocks != null && blocks.get(key).isPresent()) {
            return blocks.create(key, player);
        }
        if (furniture != null && furniture.get(key).isPresent()) {
            return furniture.create(key, player);
        }
        throw new IllegalArgumentException("Unknown item, block or furniture id: " + id);
    }

    public boolean isKnownAnyItem(String id) {
        String key = id == null ? "" : id.toLowerCase(Locale.ROOT);
        return (items != null && items.get(key).isPresent())
                || (blocks != null && blocks.get(key).isPresent())
                || (furniture != null && furniture.get(key).isPresent());
    }

    public String displayNameAny(String id) {
        String key = id == null ? "" : id.toLowerCase(Locale.ROOT);
        if (items != null && items.get(key).isPresent()) {
            String name = items.get(key).get().displayName();
            return name == null ? key : name;
        }
        if (blocks != null && blocks.get(key).isPresent()) {
            return blocks.displayName(key);
        }
        if (furniture != null && furniture.get(key).isPresent()) {
            return furniture.displayName(key);
        }
        return key;
    }

    public List<String> allAnyItemIds() {
        Set<String> ids = new LinkedHashSet<>();
        if (items != null) {
            ids.addAll(items.ids());
        }
        if (blocks != null) {
            ids.addAll(blocks.ids());
        }
        if (furniture != null) {
            ids.addAll(furniture.ids());
        }
        List<String> result = new ArrayList<>(ids);
        result.sort(String::compareTo);
        return result;
    }

    /**
     * Gives an arbitrary custom item (item/block/furniture) to a player.
     */
    public boolean giveItems(Player target, String id, int amount) {
        ItemStack prototype;
        try {
            prototype = createAnyItem(id, target);
        } catch (RuntimeException exception) {
            plugin.getLogger().warning("Cannot give unknown item '" + id + "' to "
                    + target.getName());
            return false;
        }
        int count = Math.max(1, Math.min(2304, amount));
        int maxStack = Math.max(1, prototype.getMaxStackSize());
        int remaining = count;
        while (remaining > 0) {
            int stackAmount = Math.min(remaining, maxStack);
            ItemStack stack = prototype.clone();
            stack.setAmount(stackAmount);
            for (ItemStack rest : target.getInventory().addItem(stack).values()) {
                target.getWorld().dropItemNaturally(target.getLocation(), rest);
            }
            remaining -= stackAmount;
        }
        return true;
    }

    public RecipeService recipes() {
        return recipes;
    }

    public PapiHook papi() {
        return papi;
    }

    public ModelEngineHook modelEngine() {
        return modelEngine;
    }

    public MythicMobsHook mythicMobs() {
        return mythicMobs;
    }

    public ResourcePackService resourcePack() {
        return resourcePack;
    }

    public ScriptRegistry scripts() {
        return scripts;
    }

    public ScriptScheduler scheduler() {
        return scheduler;
    }

    public ScriptEngine engine() {
        return engine;
    }

    public EffectScheduler effects() {
        return effects;
    }

    public AbilityManager abilities() {
        return abilities;
    }

    public BenchmarkService benchmark() {
        return benchmark;
    }

    public LicenseCheckService licenseCheck() {
        return licenseCheck;
    }

    public boolean isEnabled() {
        return enabled;
    }

    @Override
    public String version() {
        return plugin.getPluginMeta().getVersion();
    }
}
