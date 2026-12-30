package io.fytchj.darksnow.core.script;

import java.util.Locale;
import java.util.Set;

/**
 * Canonical event/ability trigger names.
 *
 * <p>Config and listeners use {@code on_item_right_click}; scripts write
 * {@code on item_right_click:}. Both normalize to {@code item_right_click}.</p>
 */
public final class Triggers {

    public static final String ITEM_RIGHT_CLICK = "item_right_click";
    public static final String ITEM_LEFT_CLICK = "item_left_click";
    public static final String ITEM_SNEAK_RIGHT_CLICK = "item_sneak_right_click";
    public static final String ITEM_SNEAK_LEFT_CLICK = "item_sneak_left_click";
    public static final String ITEM_HIT_ENTITY = "item_hit_entity";
    public static final String PLAYER_ATTACK = "player_attack";
    public static final String PLAYER_DAMAGED = "player_damaged";
    public static final String PLAYER_KILL = "player_kill";
    public static final String PLAYER_SWAP_HAND = "player_swap_hand";
    public static final String PLAYER_SNEAK_SWAP_HAND = "player_sneak_swap_hand";
    public static final String PLAYER_SNEAK = "player_sneak";
    public static final String PLAYER_JUMP = "player_jump";
    public static final String PLAYER_CONSUME = "player_consume";
    public static final String ITEM_DAMAGE = "item_damage";
    public static final String ITEM_BREAK = "item_break";
    public static final String BLOCK_BREAK = "block_break";
    public static final String BLOCK_PLACE = "block_place";
    public static final String PLAYER_DEATH = "player_death";
    public static final String PLAYER_RESPAWN = "player_respawn";
    public static final String PROJECTILE_HIT = "projectile_hit";

    // Global/server events used by native Denizen YAML scripts.
    public static final String PLAYER_JOIN = "player_join";
    public static final String PLAYER_QUIT = "player_quit";
    public static final String PLAYER_MOVE = "player_move";
    public static final String PLAYER_CHAT = "player_chat";
    public static final String PLAYER_DROP_ITEM = "player_drop_item";
    public static final String PLAYER_PICKUP_ITEM = "player_pickup_item";
    public static final String INVENTORY_CLICK = "inventory_click";
    public static final String INVENTORY_OPEN = "inventory_open";
    public static final String ENTITY_DAMAGED = "entity_damaged";
    public static final String ENTITY_DEATH = "entity_death";
    public static final String ENTITY_SPAWN = "entity_spawn";
    public static final String WEATHER_CHANGE = "weather_change";
    public static final String TIME_CHANGE = "time_change";
    public static final String SERVER_TICK = "server_tick";

    public static final Set<String> KNOWN = Set.of(
            ITEM_RIGHT_CLICK,
            ITEM_LEFT_CLICK,
            ITEM_SNEAK_RIGHT_CLICK,
            ITEM_SNEAK_LEFT_CLICK,
            ITEM_HIT_ENTITY,
            PLAYER_ATTACK,
            PLAYER_DAMAGED,
            PLAYER_KILL,
            PLAYER_SWAP_HAND,
            PLAYER_SNEAK_SWAP_HAND,
            PLAYER_SNEAK,
            PLAYER_JUMP,
            PLAYER_CONSUME,
            ITEM_DAMAGE,
            ITEM_BREAK,
            BLOCK_BREAK,
            BLOCK_PLACE,
            PLAYER_DEATH,
            PLAYER_RESPAWN,
            PROJECTILE_HIT,
            PLAYER_JOIN,
            PLAYER_QUIT,
            PLAYER_MOVE,
            PLAYER_CHAT,
            PLAYER_DROP_ITEM,
            PLAYER_PICKUP_ITEM,
            INVENTORY_CLICK,
            INVENTORY_OPEN,
            ENTITY_DAMAGED,
            ENTITY_DEATH,
            ENTITY_SPAWN,
            WEATHER_CHANGE,
            TIME_CHANGE,
            SERVER_TICK
    );

    private Triggers() {
    }

    public static String canonical(String raw) {
        if (raw == null) {
            return "";
        }
        String value = raw.trim().toLowerCase(Locale.ROOT).replace('-', '_');
        if (value.startsWith("on_")) {
            value = value.substring(3);
        }
        return value;
    }

    public static boolean isKnown(String canonical) {
        return KNOWN.contains(canonical);
    }
}
