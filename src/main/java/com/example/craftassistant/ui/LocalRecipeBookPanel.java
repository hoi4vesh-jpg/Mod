package com.example.craftassistant.ui;

import com.example.craftassistant.CraftAssistantClient;
import com.example.craftassistant.automation.CraftPlanner;
import com.example.craftassistant.data.RecipeDefinition;
import com.example.craftassistant.data.RecipeStore;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.CraftingScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import java.util.*;

/** Local recipe panel alongside the real vanilla crafting handler. */
public final class LocalRecipeBookPanel extends CraftingScreen {
    private final CraftingScreen original;
    private TextFieldWidget query;
    private int px,py,pw,ph,cols,rows,page;
    private boolean available;
    private boolean compact;
    public LocalRecipeBookPanel(CraftingScreen original,MinecraftClient client){
        super(original.getScreenHandler(),client.player.getInventory(),original.getTitle());
        this.original=original;
    }
    public static void toggle(MinecraftClient client,CraftingScreen table){
        if(table instanceof LocalRecipeBookPanel panel){client.setScreen(panel.original);return;}
        if(client.player==null)return;
        if(client.getWindow().getScaledWidth()<390)client.setScreen(new LocalRecipeBookScreen(table));
        else client.setScreen(new LocalRecipeBookPanel(table,client));
    }
    @Override protected void init(){
        super.init();
        if(getRecipeBookWidget().isOpen())getRecipeBookWidget().toggleOpen();
        x=(width-backgroundWidth)/2;
        // Move the vanilla recipe toggle to match the actual centered crafting screen.
        for(var child:children())if(child instanceof net.minecraft.client.gui.widget.TexturedButtonWidget button){
            button.setX(x+5);button.setY(height/2-49);
        }
        px=4;pw=Math.min(150,x-8);py=Math.max(4,y);ph=Math.min(backgroundHeight,height-py-4);
        compact=pw<85||ph<115;
        if(compact)return;
        cols=Math.max(1,(pw-12)/23);rows=Math.max(1,(ph-67)/23);
        query=new TextFieldWidget(textRenderer,px+6,py+18,pw-12,18,Text.literal("Поиск"));
        query.setPlaceholder(Text.literal("Поиск..."));query.setChangedListener(v->page=0);
    }
    private Map<String,Long> stock(){
        Map<String,Long> out=new HashMap<>();
        if(client.player!=null)for(int i=0;i<36;i++){var stack=client.player.getInventory().getStack(i);if(!stack.isEmpty())out.merge(RecipeStore.matchKey(stack),(long)stack.getCount(),Long::sum);}
        return out;
    }
    private List<RecipeDefinition> filtered(){
        String s=query==null?"":query.getText().toLowerCase(Locale.ROOT);
        var stock=stock();
        return CraftAssistantClient.STORE.all().stream().filter(r->r.label().toLowerCase(Locale.ROOT).contains(s)
            ||r.output().getName().getString().toLowerCase(Locale.ROOT).contains(s))
            .filter(r->!available||CraftPlanner.directCrafts(r,stock)>0).toList();
    }
    @Override public void render(DrawContext c,int mx,int my,float delta){
        super.render(c,mx,my,delta);
        if(compact||query==null)return;
        c.fill(px,py,px+pw,py+ph,0xFFBDBDBD);
        c.fill(px+2,py+2,px+pw-2,py+ph-2,0xFF363B43);
        c.drawCenteredTextWithShadow(textRenderer,Text.literal("Книга CA"),px+pw/2,py+6,0xFFFFFF);
        query.render(c,mx,my,delta);
        c.fill(px+6,py+38,px+pw-6,py+49,available?0xFF497551:0xFF545A63);
        c.drawCenteredTextWithShadow(textRenderer,Text.literal(available?"Доступные":"Все рецепты"),px+pw/2,py+40,0xFFFFFF);
        var list=filtered();var stock=stock();int per=cols*rows;
        int pages=Math.max(1,(list.size()+per-1)/per);page=Math.min(page,pages-1);
        RecipeDefinition hovered=null;
        for(int i=0;i<per&&page*per+i<list.size();i++){
            var r=list.get(page*per+i);int bx=px+6+(i%cols)*23,by=py+51+(i/cols)*23;
            c.fill(bx,by,bx+21,by+21,CraftPlanner.directCrafts(r,stock)>0?0xFF66886B:0xFF777D86);
            c.drawItem(r.output(),bx+2,by+2);
            if(mx>=bx&&mx<bx+21&&my>=by&&my<by+21)hovered=r;
        }
        c.drawCenteredTextWithShadow(textRenderer,"<   "+(page+1)+"/"+pages+"   >",px+pw/2,py+ph-12,0xFFFFFF);
        if(hovered!=null)c.drawTooltip(textRenderer,List.of(hovered.output().getName(),Text.literal("ЛКМ: заполнить | Shift: крафт")),mx,my);
    }
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(!compact&&mx>=px&&mx<px+pw&&my>=py&&my<py+ph){
            if(query.mouseClicked(mx,my,button)){query.setFocused(true);return true;}
            query.setFocused(false);
            if(button==0){
                if(my>=py+38&&my<py+49){available=!available;page=0;}
                else if(my>=py+ph-15){if(mx<px+pw/2)page=Math.max(0,page-1);else if((page+1)*cols*rows<filtered().size())page++;}
                else if(mx>=px+6&&my>=py+51){
                    int rx=(int)(mx-px-6),ry=(int)(my-py-51),i=page*cols*rows+(ry/23)*cols+rx/23;
                    var recipes=filtered();
                    if(rx<cols*23&&ry<rows*23&&rx%23<21&&ry%23<21&&i<recipes.size()
                        &&client.player!=null&&getScreenHandler().getCursorStack().isEmpty()
                        &&!CraftAssistantClient.AUTOMATION.isActive()&&!CraftAssistantClient.QUICK_AUTOMATION.isActive()&&!CraftAssistantClient.SORTER.active()&&!CraftAssistantClient.FARM.hasJob()){
                        if(hasShiftDown())CraftAssistantClient.QUICK_AUTOMATION.armQuickCraft(client,recipes.get(i));
                        else CraftAssistantClient.QUICK_AUTOMATION.armPlacement(client,recipes.get(i));
                    }
                }
            }
            return true;
        }
        if(query!=null)query.setFocused(false);
        boolean used=super.mouseClicked(mx,my,button);
        if(client.currentScreen==this&&getRecipeBookWidget().isOpen())client.setScreen(original);
        return used;
    }
    public boolean isSearching(){return query!=null&&query.isFocused();}
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(isSearching()&&key!=org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE){query.keyPressed(key,scan,mods);return true;}
        return super.keyPressed(key,scan,mods);
    }
    @Override public boolean charTyped(char chr,int mods){
        return query!=null&&query.isFocused()&&query.charTyped(chr,mods)||super.charTyped(chr,mods);
    }
}
