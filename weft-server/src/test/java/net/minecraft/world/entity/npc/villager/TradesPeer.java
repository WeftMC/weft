package net.minecraft.world.entity.npc.villager;

import com.mojang.serialization.DataResult;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import net.kyori.adventure.util.TriState;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.DropChances;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.waypoints.Waypoint;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.entity.CraftWanderingTrader;
import org.bukkit.event.entity.VillagerAcquireTradeEvent;
import org.bukkit.plugin.PluginManager;
import org.mockito.Mockito;
import weft.entity.Unsafely;
import weft.lane.Lane;

/** A trader whom nobody has asked for his trades, and a plugin that hears of each of them. His save, his trades and the way to the event are the code of the server. */
public final class TradesPeer implements AutoCloseable {

    /** For each event whether he was in the world. */
    public final List<Boolean> heard = new CopyOnWriteArrayList<>();
    /** How many trades went into each file, in this order. */
    public final List<Integer> files = new CopyOnWriteArrayList<>();
    private final AbstractVillager trader;
    private final Server before;

    /** @param isMap to make the trade is to look for land, as for the map of a cartographer */
    public TradesPeer(final boolean isMap) throws ReflectiveOperationException {
        final CraftWorld world = Mockito.mock(CraftWorld.class);
        Mockito.when(world.getName()).thenReturn("test");
        final ServerLevel level = Mockito.mock(ServerLevel.class);
        Mockito.when(level.getWorld()).thenReturn(world);
        final CraftWanderingTrader bukkit = Mockito.mock(CraftWanderingTrader.class);
        final SimpleContainer inventory = new SimpleContainer(8);
        final AttributeMap attributes = new AttributeMap(AttributeSupplier.builder().build());
        final VillagerTrades.ItemListing[] listings = {(of, trader, random) -> {
            if (isMap) {
                Lane.call(() -> { });
            }
            return new MerchantOffer(new ItemCost(Items.EMERALD), new ItemStack(Items.BREAD), 12, 1, 0.05F);
        }};
        this.trader = Mockito.mock(WanderingTrader.class, Mockito.withSettings().defaultAnswer(call -> switch (call.getMethod().getName()) {
            case "addAdditionalSaveData", "getOffers", "addOffersFromItemListings", "writeInventoryToTag" -> call.callRealMethod();
            case "updateTrades" -> {
                final AbstractVillager made = (AbstractVillager) call.getMock();
                made.addOffersFromItemListings(level, made.getOffers(), listings, 1);
                yield null;
            }
            case "level" -> level;
            case "getBukkitEntity" -> bukkit;
            case "getInventory" -> inventory;
            case "getAttributes" -> attributes;
            case "getSleepingPos" -> Optional.empty();
            default -> Mockito.RETURNS_DEFAULTS.answer(call);
        }));
        final Brain<?> brain = Mockito.mock(Brain.class, call -> call.getMethod().getName().equals("serializeStart") ? DataResult.success(NbtOps.INSTANCE.emptyMap()) : Mockito.RETURNS_DEFAULTS.answer(call));
        Unsafely.set(Entity.class, "random", this.trader, RandomSource.create(5L));
        Unsafely.set(LivingEntity.class, "frictionState", this.trader, TriState.NOT_SET);
        Unsafely.set(LivingEntity.class, "activeEffects", this.trader, Map.of());
        Unsafely.set(LivingEntity.class, "brain", this.trader, brain);
        Unsafely.set(LivingEntity.class, "equipment", this.trader, new EntityEquipment());
        Unsafely.set(LivingEntity.class, "locatorBarIcon", this.trader, new Waypoint.Icon());
        Unsafely.set(Mob.class, "dropChances", this.trader, DropChances.DEFAULT);
        Unsafely.set(Mob.class, "lootTable", this.trader, Optional.empty());
        Unsafely.set(Mob.class, "despawnInPeacefulOverride", this.trader, TriState.NOT_SET);
        this.trader.valid = true;
        final PluginManager plugins = Mockito.mock(PluginManager.class);
        Mockito.doAnswer(call -> {
            if (call.getArgument(0) instanceof VillagerAcquireTradeEvent) {
                Lane.call(() -> this.heard.add(this.trader.valid)); // plugins run on the server thread
            }
            return null;
        }).when(plugins).callEvent(Mockito.any());
        final Server server = Mockito.mock(Server.class);
        Mockito.when(server.getPluginManager()).thenReturn(plugins);
        this.before = server(server);
    }

    private static Server server(final Server server) throws ReflectiveOperationException {
        final Field field = Bukkit.class.getDeclaredField("server");
        field.setAccessible(true);
        final Server before = (Server) field.get(null);
        field.set(null, server);
        return before;
    }

    /** He is written with his chunk. */
    public void save() {
        final int[] trades = new int[1];
        this.trader.addAdditionalSaveData(Mockito.mock(ValueOutput.class, call -> {
            if (call.getMethod().getName().equals("store") && call.getArgument(0).equals("Offers")) {
                trades[0] = ((MerchantOffers) call.getArgument(2)).size();
            }
            return Mockito.RETURNS_DEFAULTS.answer(call);
        }));
        this.files.add(trades[0]);
    }

    /** Null if nobody has asked for them. */
    public Integer trades() {
        return this.trader.offers == null ? null : this.trader.offers.size();
    }

    /** His chunk leaves the world. */
    public void leaves() {
        this.trader.valid = false;
    }

    @Override
    public void close() throws ReflectiveOperationException {
        server(this.before);
    }
}
