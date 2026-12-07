package de.joja.headdropgravefix;

import com.artillexstudios.axgraves.api.events.GraveSpawnEvent;
import com.artillexstudios.axgraves.grave.Grave;
import com.artillexstudios.axgraves.grave.SpawnedGraves;
import me.rrs.headdrop.api.HeadDropEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Makes sure the player head HeadDrop creates on a player death ends up inside that player's AxGraves grave.
 * <p>
 * Every player death is tracked for a couple of ticks: the head(s) from {@link HeadDropEvent} and the grave from
 * {@link GraveSpawnEvent}. Any tracked head that did not make it into the grave is moved there, whether it is
 * still sitting in the death drops or is spawned as a separate item entity at the death location.
 */
public final class HeadDropGraveFix extends JavaPlugin implements Listener {

    /** How long after a death a head item spawning at the death spot is still pulled into the grave. */
    private static final int TRACK_TICKS = 2;
    private static final double CATCH_RADIUS_SQUARED = 4 * 4;

    private final Map<UUID, Death> deaths = new HashMap<>();
    private boolean debug;

    private static final class Death {
        final UUID victim;
        final String name;
        final Location location;
        final int tick;
        final List<ItemStack> pendingHeads = new ArrayList<>();
        Grave grave;

        Death(Player player) {
            this.victim = player.getUniqueId();
            this.name = player.getName();
            this.location = player.getLocation();
            this.tick = Bukkit.getCurrentTick();
        }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        debug = getConfig().getBoolean("debug", false);
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        deaths.clear();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeathStart(PlayerDeathEvent event) {
        Death death = new Death(event.getPlayer());
        deaths.put(death.victim, death);
        // Stop tracking once the death is over, even if nothing else happens.
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (deaths.remove(death.victim, death) && !death.pendingHeads.isEmpty() && death.grave != null) {
                getLogger().warning("Could not find the head of " + death.name + " to put it into their grave.");
            }
            if (debug && death.grave != null) {
                List<ItemStack> items = contents(death.grave);
                long heads = items.stream().filter(i -> i.getType() == Material.PLAYER_HEAD).count();
                log("Grave of " + death.name + ": " + items.size() + " stacks in " + death.grave.getGui().getSize()
                        + " slots, " + heads + " player head(s).");
            }
        }, TRACK_TICKS + 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeadDrop(HeadDropEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        Death death = current(victim.getUniqueId());
        if (death == null || event.getHeadItem() == null) return;
        // Keep the reference: HeadDrop adds its lore to this very stack right after the event.
        death.pendingHeads.add(event.getHeadItem());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onGraveSpawn(GraveSpawnEvent event) {
        Death death = current(event.getPlayer().getUniqueId());
        if (death != null) death.grave = event.getGrave();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeathEnd(PlayerDeathEvent event) {
        Death death = current(event.getPlayer().getUniqueId());
        if (death == null || death.pendingHeads.isEmpty()) return;
        if (event.isCancelled() || death.grave == null) {
            log(death.name + " died without a grave, leaving their head alone.");
            deaths.remove(death.victim);
            return;
        }

        // Heads already inside the grave are fine (AxGraves took them from the drops itself).
        List<ItemStack> graveItems = contents(death.grave);
        for (Iterator<ItemStack> it = death.pendingHeads.iterator(); it.hasNext(); ) {
            ItemStack head = it.next();
            if (removeOneSimilar(graveItems, head)) {
                log("Head of " + death.name + " is already in their grave.");
                it.remove();
            }
        }

        // Heads that were added to the drops after AxGraves built the grave.
        for (Iterator<ItemStack> it = death.pendingHeads.iterator(); it.hasNext(); ) {
            ItemStack head = it.next();
            if (removeOneSimilar(event.getDrops(), head)) {
                putIntoGrave(death, head);
                log("Moved head of " + death.name + " from the death drops into their grave.");
                it.remove();
            }
        }

        if (death.pendingHeads.isEmpty()) deaths.remove(death.victim);
        // Otherwise keep tracking for a moment so onItemSpawn can still catch the head.
    }

    /** Catch-all: the head was dropped into the world as its own item. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onItemSpawn(ItemSpawnEvent event) {
        if (deaths.isEmpty()) return;
        ItemStack stack = event.getEntity().getItemStack();
        if (stack.getType() != Material.PLAYER_HEAD) return;
        Location at = event.getLocation();
        int now = Bukkit.getCurrentTick();

        for (Death death : deaths.values()) {
            if (death.grave == null || now - death.tick > TRACK_TICKS) continue;
            if (death.location.getWorld() != at.getWorld()) continue;
            if (death.location.distanceSquared(at) > CATCH_RADIUS_SQUARED) continue;
            for (Iterator<ItemStack> it = death.pendingHeads.iterator(); it.hasNext(); ) {
                if (!it.next().isSimilar(stack)) continue;
                event.setCancelled(true);
                putIntoGrave(death, stack);
                log("Caught dropped head of " + death.name + " and put it into their grave.");
                it.remove();
                if (death.pendingHeads.isEmpty()) deaths.remove(death.victim);
                return;
            }
        }
    }

    private void putIntoGrave(Death death, ItemStack head) {
        Grave grave = death.grave;
        if (!SpawnedGraves.getGraves().contains(grave)) {
            // Grave is already gone (e.g. instantly emptied); don't lose the head.
            death.location.getWorld().dropItemNaturally(death.location, head);
            return;
        }
        if (grave.getGui().addItem(head.clone()).isEmpty()) {
            grave.updateHologram();
            return;
        }
        // AxGraves sizes the grave inventory exactly to the items it got, so a full grave has to be rebuilt bigger.
        death.grave = rebuildWith(grave, head);
    }

    private Grave rebuildWith(Grave old, ItemStack extra) {
        List<ItemStack> items = contents(old);
        items.add(extra.clone());

        for (HumanEntity viewer : new ArrayList<>(old.getGui().getViewers())) viewer.closeInventory();
        // Take the old grave out by hand: Grave#remove() would drop its items and XP into the world.
        SpawnedGraves.removeGrave(old);
        old.getGui().clear();
        old.getEntity().remove();
        if (old.getHologram() != null) old.getHologram().remove();

        Grave grave = new Grave(old.getLocation(), old.getPlayer(), items, old.getStoredXP(),
                old.getSpawned(), old.getTexture());
        SpawnedGraves.addGrave(grave);
        return grave;
    }

    private Death current(UUID victim) {
        Death death = deaths.get(victim);
        return death != null && death.tick == Bukkit.getCurrentTick() ? death : null;
    }

    private static List<ItemStack> contents(Grave grave) {
        List<ItemStack> items = new ArrayList<>();
        for (ItemStack item : grave.getGui().getContents()) {
            if (item != null && !item.getType().isAir()) items.add(item);
        }
        return items;
    }

    private static boolean removeOneSimilar(List<ItemStack> items, ItemStack target) {
        for (Iterator<ItemStack> it = items.iterator(); it.hasNext(); ) {
            if (target.isSimilar(it.next())) {
                it.remove();
                return true;
            }
        }
        return false;
    }

    private void log(String message) {
        if (debug) getLogger().info(message);
    }
}
