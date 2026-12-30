package io.fytchj.darksnow.core.command;

import io.fytchj.darksnow.core.DarkSnowCore;
import io.fytchj.darksnow.core.bench.BenchmarkService;
import io.fytchj.darksnow.core.items.DarkSnowItem;
import io.fytchj.darksnow.core.lang.Lang;
import io.fytchj.darksnow.core.script.runtime.ScriptEngine;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/**
 * Root {@code /ds} command.
 */
public final class DarkCommand implements TabExecutor {

    private static final String PERMISSION_GIVE = "darksnow.command.give";
    private static final String PERMISSION_RUN = "darksnow.command.run";
    private static final String PERMISSION_RELOAD = "darksnow.command.reload";
    private static final String PERMISSION_PACK = "darksnow.command.pack";
    private static final String PERMISSION_BENCH = "darksnow.command.bench";
    private static final String PERMISSION_OPEN = "darksnow.command.open";

    private final Plugin plugin;
    private final DarkSnowCore core;

    public DarkCommand(Plugin plugin, DarkSnowCore core) {
        this.plugin = plugin;
        this.core = core;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sendUsage(sender);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "give" -> give(sender, args);
            case "open", "gui" -> openGui(sender, args);
            case "run" -> run(sender, args);
            case "reload" -> reload(sender);
            case "pack" -> pack(sender);
            case "bench" -> bench(sender, args);
            default -> core.lang().send(sender, "command.unknown-subcommand", Map.of("input", args[0]));
        }
        return true;
    }

    private void give(CommandSender sender, String[] args) {
        if (!hasPermission(sender, PERMISSION_GIVE)) {
            return;
        }
        Lang lang = core.lang();
        if (args.length < 3) {
            lang.send(sender, "command.usage-give");
            return;
        }

        Player target = plugin.getServer().getPlayerExact(args[1]);
        if (target == null) {
            lang.send(sender, "command.player-not-found", Map.of("player", args[1]));
            return;
        }

        String itemId = args[2].toLowerCase(Locale.ROOT);
        if (!core.isKnownAnyItem(itemId)) {
            lang.send(sender, "command.unknown-item", Map.of("id", itemId));
            return;
        }

        int amount = 1;
        if (args.length >= 4) {
            try {
                amount = Integer.parseInt(args[3]);
            } catch (NumberFormatException exception) {
                lang.send(sender, "command.invalid-amount", Map.of("amount", args[3]));
                return;
            }
            if (amount < 1) {
                lang.send(sender, "command.invalid-amount", Map.of("amount", args[3]));
                return;
            }
        }

        ItemStack prototype = core.createAnyItem(itemId, target);
        amount = Math.min(amount, 2304);
        int maxStackSize = Math.max(1, prototype.getMaxStackSize());

        boolean dropped = false;
        int remaining = amount;
        while (remaining > 0) {
            int chunk = Math.min(remaining, maxStackSize);
            ItemStack stack = prototype.clone();
            stack.setAmount(chunk);

            Map<Integer, ItemStack> leftover = target.getInventory().addItem(stack);
            for (ItemStack rest : leftover.values()) {
                target.getWorld().dropItemNaturally(target.getLocation(), rest);
                dropped = true;
            }
            remaining -= chunk;
        }

        String itemName = core.displayNameAny(itemId);

        lang.send(target, "command.give-success-target", Map.of(
                "amount", Integer.toString(amount),
                "item", itemName
        ));
        if (!(sender instanceof Player player && player.getUniqueId().equals(target.getUniqueId()))) {
            lang.send(sender, "command.give-success-sender", Map.of(
                    "amount", Integer.toString(amount),
                    "item", itemName,
                    "player", target.getName()
            ));
        }
        if (dropped) {
            lang.send(sender, "command.give-inventory-full");
        }
    }

    private void openGui(CommandSender sender, String[] args) {
        if (!hasPermission(sender, PERMISSION_OPEN)) {
            return;
        }
        Lang lang = core.lang();
        if (args.length < 3) {
            lang.send(sender, "command.usage-open");
            return;
        }
        Player target = plugin.getServer().getPlayerExact(args[1]);
        if (target == null) {
            lang.send(sender, "command.player-not-found", Map.of("player", args[1]));
            return;
        }
        String guiId = args[2].toLowerCase(Locale.ROOT);
        if (!core.guis().exists(guiId)) {
            lang.send(sender, "command.gui-not-found", Map.of("id", guiId));
            return;
        }
        if (core.guis().open(target, guiId)) {
            lang.send(sender, "command.open-success", Map.of(
                    "player", target.getName(),
                    "gui", guiId
            ));
        }
    }

    private void run(CommandSender sender, String[] args) {
        if (!hasPermission(sender, PERMISSION_RUN)) {
            return;
        }
        if (args.length < 2) {
            core.lang().send(sender, "command.usage-run");
            return;
        }
        String scriptName = args[1];
        List<String> scriptArgs = args.length > 2
                ? List.of(Arrays.copyOfRange(args, 2, args.length))
                : List.of();
        Player player = sender instanceof Player commandPlayer ? commandPlayer : null;
        ScriptEngine.RunResult result = core.engine().runScript(scriptName, player, scriptArgs);
        switch (result) {
            case NOT_FOUND -> core.lang().send(sender, "command.script-not-found",
                    Map.of("script", scriptName));
            case NO_ENTRY -> core.lang().send(sender, "command.script-no-entry",
                    Map.of("script", scriptName));
            case STARTED -> core.lang().send(sender, "command.run-started",
                    Map.of("script", scriptName));
        }
    }

    private void reload(CommandSender sender) {
        if (!hasPermission(sender, PERMISSION_RELOAD)) {
            return;
        }
        core.reload();
        core.lang().send(sender, "command.reload-success");
    }

    private void pack(CommandSender sender) {
        if (!hasPermission(sender, PERMISSION_PACK)) {
            return;
        }
        core.lang().send(sender, "command.pack-building");
        core.resourcePack().reloadAsync(true, result -> {
            if (!result.success() || result.url() == null) {
                core.lang().send(sender, "command.pack-unavailable");
                return;
            }
            core.lang().send(sender, result.built() ? "command.pack-success" : "command.pack-unchanged", Map.of(
                    "url", result.url(),
                    "hash", result.sha1Hex()
            ));
        });
    }

    private void bench(CommandSender sender, String[] args) {
        if (!hasPermission(sender, PERMISSION_BENCH)) {
            return;
        }
        int iterations = 500;
        if (args.length >= 2) {
            try {
                iterations = Integer.parseInt(args[1]);
            } catch (NumberFormatException exception) {
                core.lang().send(sender, "command.invalid-amount", Map.of("amount", args[1]));
                return;
            }
        }
        core.lang().send(sender, "command.bench-running", Map.of(
                "iterations", Integer.toString(Math.max(10, Math.min(10_000, iterations)))
        ));
        BenchmarkService.Report report = core.benchmark().run(iterations);
        core.lang().send(sender, "command.bench-result", Map.of("result", report.format()));
    }

    private void sendUsage(CommandSender sender) {
        Lang lang = core.lang();
        lang.send(sender, "command.usage-header");
        if (sender.hasPermission(PERMISSION_GIVE)) {
            lang.send(sender, "command.usage-give");
        }
        if (sender.hasPermission(PERMISSION_OPEN)) {
            lang.send(sender, "command.usage-open");
        }
        if (sender.hasPermission(PERMISSION_RUN)) {
            lang.send(sender, "command.usage-run");
        }
        if (sender.hasPermission(PERMISSION_RELOAD)) {
            lang.send(sender, "command.usage-reload");
        }
        if (sender.hasPermission(PERMISSION_PACK)) {
            lang.send(sender, "command.usage-pack");
        }
        if (sender.hasPermission(PERMISSION_BENCH)) {
            lang.send(sender, "command.usage-bench");
        }
    }

    private boolean hasPermission(CommandSender sender, String permission) {
        if (sender.hasPermission(permission)) {
            return true;
        }
        core.lang().send(sender, "command.no-permission");
        return false;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subcommands = new ArrayList<>();
            if (sender.hasPermission(PERMISSION_GIVE)) {
                subcommands.add("give");
            }
            if (sender.hasPermission(PERMISSION_OPEN)) {
                subcommands.add("open");
            }
            if (sender.hasPermission(PERMISSION_RUN)) {
                subcommands.add("run");
            }
            if (sender.hasPermission(PERMISSION_RELOAD)) {
                subcommands.add("reload");
            }
            if (sender.hasPermission(PERMISSION_PACK)) {
                subcommands.add("pack");
            }
            if (sender.hasPermission(PERMISSION_BENCH)) {
                subcommands.add("bench");
            }
            return filter(subcommands, args[0]);
        }

        if (args[0].equalsIgnoreCase("bench")) {
            if (args.length == 2) {
                return filter(List.of("100", "500", "1000"), args[1]);
            }
            return List.of();
        }

        if (args[0].equalsIgnoreCase("run")) {
            if (args.length == 2) {
                return filter(core.scripts().names(), args[1]);
            }
            return List.of();
        }

        if (args[0].equalsIgnoreCase("open") || args[0].equalsIgnoreCase("gui")) {
            if (args.length == 2) {
                return filter(plugin.getServer().getOnlinePlayers().stream()
                        .map(Player::getName)
                        .toList(), args[1]);
            }
            if (args.length == 3) {
                return filter(core.guis().ids(), args[2]);
            }
            return List.of();
        }

        if (!args[0].equalsIgnoreCase("give")) {
            return List.of();
        }

        return switch (args.length) {
            case 2 -> filter(plugin.getServer().getOnlinePlayers().stream()
                    .map(Player::getName)
                    .toList(), args[1]);
            case 3 -> filter(core.allAnyItemIds(), args[2]);
            case 4 -> filter(List.of("1", "16", "64"), args[3]);
            default -> List.of();
        };
    }

    private static List<String> filter(List<String> values, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        return values.stream()
                .filter(value -> value.toLowerCase(Locale.ROOT).startsWith(lower))
                .toList();
    }
}
