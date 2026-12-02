package dev.privalo.claims.gui;

import dev.privalo.claims.RadiantClaims;
import dev.privalo.claims.claim.Claim;
import dev.privalo.claims.claim.ClaimRole;
import dev.privalo.claims.claim.ClaimType;
import org.bukkit.Chunk;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Map of nearby chunks (7 × 4 around the viewer, north at the top). Left-click on a free chunk claims it,
 * right-click on one of your chunk claims releases it.
 */
public final class ChunkMapMenu extends Menu {

    private final Runnable back;

    public ChunkMapMenu(RadiantClaims plugin, Player viewer, Runnable back) {
        super(plugin, viewer);
        this.back = back;
    }

    @Override
    protected String title() {
        Chunk chunk = viewer.getLocation().getChunk();
        return items().title("chunk-map", "x", String.valueOf(chunk.getX()), "z", String.valueOf(chunk.getZ()));
    }

    @Override
    protected int rows() {
        return 6;
    }

    @Override
    protected void build() {
        int centerX = viewer.getLocation().getBlockX() >> 4;
        int centerZ = viewer.getLocation().getBlockZ() >> 4;
        String world = viewer.getWorld().getName();
        for (int row = 1; row <= 4; row++) {
            for (int column = 1; column <= 7; column++) {
                int cx = centerX + column - 4;
                int cz = centerZ + row - 2;
                Claim claim = plugin.claims().atChunk(world, cx, cz);
                boolean here = cx == centerX && cz == centerZ;
                String key;
                if (claim == null) {
                    key = "map-wild";
                } else if (claim.owner().equals(viewer.getUniqueId())) {
                    key = "map-own";
                } else if (claim.roleOf(viewer.getUniqueId()).atLeast(ClaimRole.MEMBER)) {
                    key = "map-member";
                } else {
                    key = "map-other";
                }
                String[] kv = {"x", String.valueOf(cx), "z", String.valueOf(cz),
                        "owner", claim == null ? "-" : claim.ownerName(), "name", claim == null ? "-" : claim.name(),
                        "here", here ? plugin.msg().raw("map-here-label") : ""};
                ItemStack icon = items().button(here ? key + "-here" : key, kv);
                set(row * 9 + column, icon, click -> {
                    if (click.isLeftClick() && claim == null) {
                        if (plugin.claims().claimChunk(viewer, viewer.getWorld(), cx, cz) != null) {
                            open();
                        }
                    } else if (click.isRightClick() && claim != null && claim.type() == ClaimType.CHUNK) {
                        if (plugin.claims().unclaimChunk(viewer, viewer.getWorld(), cx, cz)) {
                            open();
                        }
                    }
                });
            }
        }
        set(4, items().button("map-legend", "chunks", String.valueOf(plugin.claims().countChunks(viewer.getUniqueId())),
                "max", plugin.claims().maxChunks(viewer) == Integer.MAX_VALUE ? "∞" : String.valueOf(plugin.claims().maxChunks(viewer))), null);
        if (back != null) {
            set(49, items().button("back"), click -> back.run());
        } else {
            set(49, items().button("close"), click -> close());
        }
    }
}
