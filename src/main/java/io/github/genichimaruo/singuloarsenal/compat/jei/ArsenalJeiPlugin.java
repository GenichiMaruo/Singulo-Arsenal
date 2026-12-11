package io.github.genichimaruo.singuloarsenal.compat.jei;

import io.github.genichimaruo.singuloarsenal.ArsenalItems;
import io.github.genichimaruo.singuloarsenal.SinguloArsenal;
import io.github.genichimaruo.singuloarsenal.client.RailgunClient;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Keeps the railgun a secret until it is earned. Singulo hides the gunner android and her design memory from JEI, and this gun is
 * built from that memory, so neither the gun nor its precision assembler recipe is listed until the player has held the memory once.
 * The server tells the client when that happens ({@link RailgunClient#designKnown()}), and from then on JEI shows both, in this and
 * every later session. Optional: never loaded without JEI.
 */
@JeiPlugin
public final class ArsenalJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID = SinguloArsenal.id("jei");

    private static IJeiRuntime runtime;
    /** What JEI is showing now. Every item starts out listed. */
    private static boolean itemShown;
    private static ClientLevel recipeLevel;
    private static Boolean recipesShown;
    private static boolean listening;

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime available) {
        runtime = available;
        itemShown = true;
        recipeLevel = null;
        recipesShown = null;
        if (!listening) {
            NeoForge.EVENT_BUS.addListener(ArsenalJeiPlugin::tick);
            listening = true;
        }
        reconcile();
    }

    @Override
    public void onRuntimeUnavailable() {
        runtime = null;
        recipeLevel = null;
        recipesShown = null;
    }

    private static void tick(ClientTickEvent.Post event) {
        reconcile();
    }

    private static void reconcile() {
        var mc = Minecraft.getInstance();
        if (runtime == null) return;
        // Without a player there is nobody it could have been revealed to; keep it hidden.
        boolean unlocked = mc.player != null && RailgunClient.designKnown();
        if (unlocked != itemShown) {
            List<ItemStack> gun = List.of(new ItemStack(ArsenalItems.ASSEMBLY_RAILGUN.get()));
            if (unlocked) runtime.getIngredientManager().addIngredientsAtRuntime(VanillaTypes.ITEM_STACK, gun);
            else runtime.getIngredientManager().removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, gun);
            itemShown = unlocked;
        }
        // Runtime setup may precede the world. Revisit the recipe as soon as a world is available.
        if (recipeLevel != mc.level) {
            recipeLevel = mc.level;
            recipesShown = null;
        }
        if (recipeLevel != null && (recipesShown == null || recipesShown != unlocked)) {
            runtime.getRecipeManager().createRecipeCategoryLookup().includeHidden().get()
                    .forEach(category -> toggle(category.getRecipeType(), unlocked, mc));
            recipesShown = unlocked;
        }
    }

    private static <T> void toggle(RecipeType<T> type, boolean show, Minecraft mc) {
        var manager = runtime.getRecipeManager();
        List<T> ours = manager.createRecipeLookup(type).includeHidden().get().filter(recipe -> makesRailgun(recipe, mc)).toList();
        if (ours.isEmpty()) return;
        if (show) manager.unhideRecipes(type, ours);
        else manager.hideRecipes(type, ours);
    }

    private static boolean makesRailgun(Object entry, Minecraft mc) {
        Object value = entry instanceof RecipeHolder<?> holder ? holder.value() : entry;
        return value instanceof Recipe<?> recipe && mc.level != null
                && recipe.getResultItem(mc.level.registryAccess()).is(ArsenalItems.ASSEMBLY_RAILGUN.get());
    }
}
