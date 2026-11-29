package dev.urinth.recordable;

import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Notices the moments that are worth a clip (the player dies, arrives in another dimension, earns an advancement, kills a hostile mob)
 * and tells {@link Replay}, which saves the clip a few seconds later. It only watches; it never changes anything in the game. Anything
 * unexpected switches the detectors off (and says so in the log) instead of reaching the game.
 */
final class ReplayEvents {
    private static final Logger LOG = LoggerFactory.getLogger("Record-able Lite");
    /** How long after a hit a death of the same mob still counts as the player's kill. */
    private static final long HIT_MEMORY_NS = 8_000_000_000L;
    private static final int MAX_TRACKED = 32;
    private static final long DEATH_POST_ROLL_MS = 3_000;
    private static final long DIMENSION_POST_ROLL_MS = 4_000;
    private static final long ADVANCEMENT_POST_ROLL_MS = 3_000;
    private static final long KILL_POST_ROLL_MS = 2_000;

    private record Hit(Entity entity, long ns) {
    }

    private final Replay replay;
    /** The mobs the player hit lately, by id. Filled on the game thread. */
    private final Map<Integer, Hit> hits = new ConcurrentHashMap<>();
    /** Reasons that arrived as game messages (an advancement), waiting for the next tick. */
    private final ConcurrentLinkedQueue<String> queued = new ConcurrentLinkedQueue<>();
    private String dimension;
    private boolean wasDead;
    private volatile boolean failed;

    ReplayEvents(Replay replay) {
        this.replay = replay;
    }

    /** Connects the detectors to the game's events. */
    void register() {
        AttackEntityCallback.EVENT.register(this::onAttack);
        ClientReceiveMessageEvents.GAME.register(this::onGameMessage);
    }

    private void disable(Throwable t) {
        if (!failed) {
            failed = true;
            LOG.warn("The automatic clip detectors are switched off after a problem", t);
        }
    }

    // ---- what the game tells us -----------------------------------------------------------------------------------------------

    /** The player hits something. In a single-player world the server side calls this too (on its own thread); only the client's counts. */
    private InteractionResult onAttack(Player player, Level level, InteractionHand hand, Entity target, EntityHitResult hit) {
        try {
            if (!failed && level instanceof ClientLevel && RecordableLite.settings().autoClip && target instanceof LivingEntity
                    && player == Minecraft.getInstance().player && (target instanceof Enemy || target instanceof Player)) {
                long now = System.nanoTime();
                if (hits.size() >= MAX_TRACKED) {
                    forgetOld(now);
                }
                if (hits.size() < MAX_TRACKED) {
                    hits.put(target.getId(), new Hit(target, now));
                }
            }
        } catch (Throwable t) {
            disable(t);
        }
        return InteractionResult.PASS;
    }

    /** A message from the game or the server arrives. The announcement that the player earned an advancement is one. */
    private void onGameMessage(Component message, boolean overlay) {
        try {
            if (failed || overlay || !RecordableLite.settings().autoClip) {
                return;
            }
            if (message.getContents() instanceof TranslatableContents translatable) {
                String key = translatable.getKey();
                if (key != null && key.startsWith("chat.type.advancement.")) {
                    LocalPlayer me = Minecraft.getInstance().player;
                    Object[] args = translatable.getArgs();
                    if (me != null && args.length > 0 && isMe(args[0], me.getName().getString())) {
                        queued.add("advancement");
                    }
                }
            }
        } catch (Throwable t) {
            disable(t);
        }
    }

    /** True if the name in an announcement is the player's (a team may add a prefix or a suffix to it). */
    static boolean isMe(Object shown, String myName) {
        String who = shown instanceof Component c ? c.getString() : String.valueOf(shown);
        if (who == null || who.isEmpty() || myName == null || myName.isEmpty()) {
            return false;
        }
        return who.equals(myName) || who.contains(myName);
    }

    // ---- every game tick ------------------------------------------------------------------------------------------------------

    /** Looks for the moments worth a clip. Game thread. */
    void tick(Minecraft mc, Settings s, long nowNs) {
        if (failed) {
            return;
        }
        try {
            LocalPlayer player = mc.player;
            ClientLevel level = mc.level;
            if (player == null || level == null) {
                dimension = null;                              // leaving a world: the next one starts without a "new dimension"
                wasDead = false;
                hits.clear();
                queued.clear();
                return;
            }
            if (!s.autoClip) {
                hits.clear();
                queued.clear();
                return;
            }
            String dim = level.dimension().location().toString();
            if (dimension != null && !dimension.equals(dim)) {
                replay.trigger("dimension", DIMENSION_POST_ROLL_MS, s, nowNs);
            }
            dimension = dim;

            boolean dead = player.isDeadOrDying();
            if (dead && !wasDead) {
                replay.trigger("death", DEATH_POST_ROLL_MS, s, nowNs);
            }
            wasDead = dead;

            if (!hits.isEmpty()) {
                for (Iterator<Map.Entry<Integer, Hit>> it = hits.entrySet().iterator(); it.hasNext(); ) {
                    Hit h = it.next().getValue();
                    Entity e = h.entity();
                    if (e instanceof LivingEntity living && living.isDeadOrDying()) {
                        it.remove();
                        replay.trigger("kill", KILL_POST_ROLL_MS, s, nowNs);
                    } else if (nowNs - h.ns() > HIT_MEMORY_NS || e.isRemoved()) {
                        it.remove();                           // it got away, or it was removed for another reason than dying
                    }
                }
            }
            String reason;
            while ((reason = queued.poll()) != null) {
                replay.trigger(reason, ADVANCEMENT_POST_ROLL_MS, s, nowNs);
            }
        } catch (Throwable t) {
            disable(t);
        }
    }

    private void forgetOld(long now) {
        hits.values().removeIf(h -> now - h.ns() > HIT_MEMORY_NS);
    }
}
