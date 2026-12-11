package io.github.genichimaruo.singuloarsenal.compat.jei;

import io.github.genichimaruo.singuloarsenal.ArsenalItems;
import io.github.genichimaruo.singuloarsenal.SinguloArsenal;
import io.github.genichimaruo.singuloarsenal.client.RailgunClient;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.multiplayer.ClientLevel;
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
    private static final Identifier UID = SinguloArsenal.id("jei");

    private static IJeiRuntime runtime;
    /** What JEI is showing now. Every item starts out listed. */
    private static boolean shown;
    private static ClientLevel recipesFor;
    private static Boolean recipesShown;
    private static boolean listening;

    @Override
    public Identifier getPluginUid() {
        return UID;
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime available) {
        runtime = available;
        shown = true;
        recipesFor = null;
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
        recipesFor = null;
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
        if (unlocked != shown) showItem(unlocked);
        if (mc.level != recipesFor) {
            recipesFor = mc.level;
            recipesShown = null;
        }
        if (mc.level != null && (recipesShown == null || recipesShown != unlocked)) {
            runtime.getRecipeManager().createRecipeCategoryLookup().includeHidden().get()
                    .forEach(category -> toggle(category.getRecipeType(), unlocked));
            recipesShown = unlocked;
        }
    }

    private static void showItem(boolean show) {
        List<ItemStack> gun = List.of(new ItemStack(ArsenalItems.ASSEMBLY_RAILGUN.get()));
        if (show) runtime.getIngredientManager().addIngredientsAtRuntime(VanillaTypes.ITEM_STACK, gun);
        else runtime.getIngredientManager().removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, gun);
        shown = show;
    }

    private static <T> void toggle(IRecipeType<T> type, boolean show) {
        var manager = runtime.getRecipeManager();
        List<T> ours = manager.createRecipeLookup(type).includeHidden().get().filter(ArsenalJeiPlugin::makesRailgun).toList();
        if (ours.isEmpty()) return;
        if (show) manager.unhideRecipes(type, ours);
        else manager.hideRecipes(type, ours);
    }

    private static boolean makesRailgun(Object entry) {
        // Some integrations preserve the recipe holder; Singulo's JEI category supplies the recipe itself.
        if (entry instanceof RecipeHolder<?> holder && holder.id().identifier().equals(SinguloArsenal.id("assembly_railgun"))) return true;
        Object value = entry instanceof RecipeHolder<?> holder ? holder.value() : entry;
        if (!value.getClass().getName().equals("io.github.genichimaruo.singulo.recipe.MachineRecipe")) return false;
        try {
            return value.getClass().getMethod("result").invoke(value) instanceof ItemStack output && output.is(ArsenalItems.ASSEMBLY_RAILGUN.get());
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }
}
