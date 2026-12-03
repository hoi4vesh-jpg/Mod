package com.example.craftassistant.ui;

import com.example.craftassistant.CraftAssistantClient;
import com.example.craftassistant.data.RecipeDefinition;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Two-page recipe manager. It deliberately switches between the library and
 * the editor on small scaled resolutions (for example Minecraft GUI scale 4),
 * rather than squeezing two columns into a screen that cannot fit them.
 */
public final class CraftAssistantScreen extends Screen {
    private static final int ROW_HEIGHT = 28;
    private static final int OUTER_MARGIN = 5;

    private boolean settingsPage;
    private int panelX;
    private int panelY;
    private int panelWidth;
    private int panelHeight;
    private int listTop;
    private int visibleRows;
    private int listOffset;
    private int selectedIndex = -1;
    private int groupFieldWidth;
    private int amountFieldWidth;
    private int settingsNameLabelY;
    private int settingsGroupLabelY;
    private int settingsActionLabelY;
    private int settingsExtraLabelY;
    private boolean settingsNarrow;
    private boolean settingsTightWidth;
    private boolean settingsCompactHeight;
    private boolean settingsShowMessage;
    private int settingsStatusY;
    private int settingsMessageY;
    private int settingsAutoY;
    private int settingsFooterY;

    private final List<Integer> filteredIndices = new ArrayList<>();
    private TextFieldWidget searchField;
    private TextFieldWidget labelField;
    private TextFieldWidget groupField;
    private TextFieldWidget levelField;
    private TextFieldWidget amountField;
    private TextFieldWidget radiusField;
    private TextFieldWidget delayField;
    private TextFieldWidget burstField;
    private TextFieldWidget sweepsField;

    private ButtonWidget recipesTab;
    private ButtonWidget settingsTab;
    private ButtonWidget previousButton;
    private ButtonWidget nextButton;
    private ButtonWidget saveButton;
    private ButtonWidget deleteButton;
    private ButtonWidget startButton;
    private ButtonWidget stopButton;
    private ButtonWidget autoSpeedButton;
    private ButtonWidget quickBindButton;

    private String message = "Запиши рецепт в обычном верстаке клавишей R.";
    private int messageColor = 0xFFB8C7D9;

    public CraftAssistantScreen() {
        this(false, CraftAssistantClient.STORE.size() == 0
                ? -1 : CraftAssistantClient.STORE.size() - 1, 0);
    }

    private CraftAssistantScreen(boolean settingsPage, int selectedIndex, int listOffset) {
        super(Text.literal("Craft Assistant"));
        this.settingsPage = settingsPage;
        this.selectedIndex = selectedIndex;
        this.listOffset = listOffset;
    }

    private void switchPage(boolean settings) {
        client.setScreen(new CraftAssistantScreen(settings, selectedIndex, listOffset));
    }

    @Override
    protected void init() {
        panelX = OUTER_MARGIN;
        panelY = OUTER_MARGIN;
        panelWidth = Math.max(1, width - OUTER_MARGIN * 2);
        panelHeight = Math.max(1, height - OUTER_MARGIN * 2);

        int innerX = panelX + 7;
        int innerWidth = panelWidth - 14;
        int tabY = panelY + 25;
        int tabGap = 4;
        int tabWidth = Math.min(112, (innerWidth - tabGap) / 2);

        recipesTab = addDrawableChild(ButtonWidget.builder(Text.literal("РЕЦЕПТЫ"), button ->
                switchPage(false))
                .dimensions(innerX, tabY, tabWidth, 19).build());

        settingsTab = addDrawableChild(ButtonWidget.builder(Text.literal("НАСТРОЙКИ"), button ->
                switchPage(true))
                .dimensions(innerX + tabWidth + tabGap, tabY, tabWidth, 19).build());

        if (!settingsPage) initRecipePage(innerX, innerWidth);
        else initSettingsPage(innerX, innerWidth);

        updatePageButtons();
    }

    private void initRecipePage(int innerX, int innerWidth) {
        searchField = new TextFieldWidget(textRenderer, innerX, panelY + 64,
                innerWidth, 19, Text.literal("Поиск по названию или группе"));
        searchField.setMaxLength(80);
        searchField.setPlaceholder(Text.literal("Поиск рецептов..."));
        searchField.setChangedListener(value -> {
            listOffset = 0;
            rebuildFilter();
        });
        addDrawableChild(searchField);

        listTop = panelY + 88;
        int listBottom = panelY + panelHeight - 47;
        visibleRows = Math.max(1, (listBottom - listTop) / ROW_HEIGHT);

        int footerY = panelY + panelHeight - 38;
        previousButton = addDrawableChild(ButtonWidget.builder(Text.literal("‹"), button -> {
            listOffset = Math.max(0, listOffset - visibleRows);
            updatePageButtons();
        }).dimensions(innerX, footerY, 28, 19).build());

        nextButton = addDrawableChild(ButtonWidget.builder(Text.literal("›"), button -> {
            listOffset = Math.min(maxListOffset(), listOffset + visibleRows);
            updatePageButtons();
        }).dimensions(innerX + 33, footerY, 28, 19).build());

        rebuildFilter();
        updatePageButtons();
    }

    private void initSettingsPage(int innerX, int innerWidth) {
        RecipeDefinition selected = CraftAssistantClient.STORE.get(selectedIndex);
        settingsCompactHeight = panelHeight < 330;
        settingsTightWidth = innerWidth < 560;
        settingsNarrow = !settingsCompactHeight && innerWidth < 680;
        int gap = Math.max(4, Math.min(7, innerWidth / 100));

        // Short screens use a deliberately compact, fixed layout: no recipe
        // preview or help paragraph is drawn over the inputs/footer.
        if (settingsCompactHeight) {
            settingsNameLabelY = panelY + 48;
            settingsGroupLabelY = panelY + 88;
            settingsActionLabelY = panelY + 128;
            settingsExtraLabelY = settingsActionLabelY;
        } else {
            settingsNameLabelY = panelY + 64;
            settingsGroupLabelY = panelY + 105;
            settingsActionLabelY = panelY + 146;
            settingsExtraLabelY = settingsNarrow ? settingsActionLabelY + 36 : settingsActionLabelY;
        }

        settingsFooterY = panelY + panelHeight - 26;

        labelField = new TextFieldWidget(textRenderer, innerX, settingsNameLabelY + 13,
                innerWidth, 20, Text.literal("Имя рецепта"));
        labelField.setMaxLength(64);
        labelField.setPlaceholder(Text.literal("Понятное название рецепта"));
        if (selected != null) labelField.setText(selected.label());
        addDrawableChild(labelField);

        int levelWidth = Math.max(64, Math.min(112, innerWidth / 4));
        groupFieldWidth = Math.max(60, innerWidth - levelWidth - gap);
        groupField = new TextFieldWidget(textRenderer, innerX, settingsGroupLabelY + 13,
                groupFieldWidth, 20, Text.literal("Группа"));
        groupField.setMaxLength(48);
        groupField.setPlaceholder(Text.literal("Группа рецептов"));
        groupField.setText(selected == null ? "default" : selected.group());
        addDrawableChild(groupField);

        levelField = new TextFieldWidget(textRenderer, innerX + groupFieldWidth + gap,
                settingsGroupLabelY + 13, levelWidth, 20, Text.literal("Уровень"));
        levelField.setMaxLength(6);
        levelField.setTextPredicate(value -> value.isEmpty() || value.matches("\\d{0,6}"));
        levelField.setText(selected == null ? "0" : Integer.toString(selected.level()));
        addDrawableChild(levelField);

        int quantityWidth;
        int radiusWidth;
        int delayWidth;
        int burstWidth;
        int sweepsWidth;
        int quantityY = settingsActionLabelY + 13;
        int controlY = settingsNarrow ? settingsExtraLabelY + 13 : quantityY;
        int availableWidth = innerWidth - gap * 4;

        if (settingsNarrow) {
            quantityWidth = innerWidth;
            radiusWidth = delayWidth = burstWidth = sweepsWidth = availableWidth / 4;
        } else {
            radiusWidth = Math.max(40, innerWidth / 10);
            delayWidth = Math.max(44, innerWidth / 8);
            burstWidth = Math.max(40, innerWidth / 9);
            sweepsWidth = Math.max(40, innerWidth / 10);
            quantityWidth = Math.max(55,
                    innerWidth - radiusWidth - delayWidth - burstWidth - sweepsWidth - gap * 4);
        }
        amountFieldWidth = quantityWidth;

        amountField = new TextFieldWidget(textRenderer, innerX, quantityY,
                quantityWidth, 20, Text.literal("Количество"));
        amountField.setMaxLength(9);
        amountField.setText("1");
        amountField.setTextPredicate(value -> value.isEmpty() || value.matches("\\d{0,9}"));
        addDrawableChild(amountField);

        int x = innerX + (settingsNarrow ? 0 : quantityWidth + gap);
        radiusField = new TextFieldWidget(textRenderer, x, controlY,
                radiusWidth, 20, Text.literal("Радиус"));
        radiusField.setMaxLength(1);
        radiusField.setText(Integer.toString(CraftAssistantClient.STORE.getChestSearchRadius()));
        radiusField.setTextPredicate(value -> value.isEmpty() || value.matches("\\d"));
        addDrawableChild(radiusField);

        x += radiusWidth + gap;
        delayField = new TextFieldWidget(textRenderer, x, controlY,
                delayWidth, 20, Text.literal("Интервал"));
        delayField.setMaxLength(2);
        delayField.setText(Integer.toString(CraftAssistantClient.STORE.getActionDelayTicks()));
        delayField.setTextPredicate(value -> value.isEmpty() || value.matches("\\d{0,2}"));
        addDrawableChild(delayField);

        x += delayWidth + gap;
        burstField = new TextFieldWidget(textRenderer, x, controlY,
                burstWidth, 20, Text.literal("Кликов/тик"));
        burstField.setMaxLength(2);
        burstField.setText(Integer.toString(CraftAssistantClient.STORE.getClickBurstSize()));
        burstField.setTextPredicate(value -> value.isEmpty() || value.matches("\\d{0,2}"));
        addDrawableChild(burstField);

        x += burstWidth + gap;
        sweepsField = new TextFieldWidget(textRenderer, x, controlY,
                sweepsWidth, 20, Text.literal("Обходы"));
        sweepsField.setMaxLength(2);
        sweepsField.setText(Integer.toString(CraftAssistantClient.STORE.getMaxContainerSweeps()));
        sweepsField.setTextPredicate(value -> value.isEmpty() || value.matches("\\d{0,2}"));
        addDrawableChild(sweepsField);

        boolean sideBySide = innerWidth >= 320;
        settingsAutoY = settingsCompactHeight ? panelY + 165
                : settingsNarrow ? panelY + 228 : panelY + 188;
        int autoWidth = sideBySide ? Math.min(190, innerWidth / 2 - 4) : innerWidth;
        autoSpeedButton = addDrawableChild(ButtonWidget.builder(
                Text.literal(autoSpeedButtonText()), button -> {
                    boolean enabled = !CraftAssistantClient.STORE.isAutoSpeedEnabled();
                    CraftAssistantClient.STORE.setAutoSpeedEnabled(enabled);
                    autoSpeedButton.setMessage(Text.literal(autoSpeedButtonText()));
                    setMessage(enabled
                            ? "Автоскорость включена: темп меняется по отклику сервера."
                            : "Ручной режим: используются интервал и клики за тик.", 0xFFB8C7D9);
                }).dimensions(innerX, settingsAutoY, autoWidth, 20).build());

        int quickY = sideBySide ? settingsAutoY : settingsAutoY + 22;
        int quickX = sideBySide ? innerX + autoWidth + 6 : innerX;
        int quickWidth = sideBySide ? innerWidth - autoWidth - 6 : innerWidth;
        quickBindButton = addDrawableChild(ButtonWidget.builder(
                Text.literal(quickBindButtonText()), button -> {
                    RecipeDefinition selectedForQuick = CraftAssistantClient.STORE.get(selectedIndex);
                    if (selectedForQuick == null) {
                        setMessage("Сначала выбери рецепт, который нужно назначить на N.", 0xFFFFCC66);
                        return;
                    }
                    CraftAssistantClient.STORE.setQuickRecipe(selectedForQuick);
                    quickBindButton.setMessage(Text.literal(quickBindButtonText()));
                    setMessage("Быстрый рецепт N: " + selectedForQuick.label()
                            + ". Нажми N в игровом мире или у верстака.", 0xFF79D7A5);
                }).dimensions(quickX, quickY, quickWidth, 20).build());

        int buttonsTop = sideBySide ? settingsAutoY + 20 : settingsAutoY + 42;
        settingsStatusY = Math.min(buttonsTop + 6, settingsFooterY - 18);
        settingsMessageY = settingsStatusY + 12;
        settingsShowMessage = !settingsCompactHeight && settingsMessageY + 9 < settingsFooterY - 2;

        int buttonGap = 3;
        int buttonWidth = Math.max(1, (innerWidth - buttonGap * 3) / 4);

        saveButton = addDrawableChild(ButtonWidget.builder(Text.literal("Сохранить"), button -> saveSettings())
                .dimensions(innerX, settingsFooterY, buttonWidth, 20).build());

        deleteButton = addDrawableChild(ButtonWidget.builder(Text.literal("Удалить"), button -> deleteSelected())
                .dimensions(innerX + buttonWidth + buttonGap, settingsFooterY, buttonWidth, 20).build());

        startButton = addDrawableChild(ButtonWidget.builder(Text.literal("▶ Старт"), button -> start())
                .dimensions(innerX + (buttonWidth + buttonGap) * 2, settingsFooterY, buttonWidth, 20).build());

        stopButton = addDrawableChild(ButtonWidget.builder(Text.literal("■ Стоп"),
                        button -> CraftAssistantClient.AUTOMATION.stop(client))
                .dimensions(innerX + (buttonWidth + buttonGap) * 3, settingsFooterY, buttonWidth, 20).build());

        updateActionButtons();
    }

    private static String autoSpeedButtonText() {
        return CraftAssistantClient.STORE.isAutoSpeedEnabled()
                ? "Автоскорость: ВКЛ" : "Автоскорость: ВЫКЛ";
    }

    private static String quickBindButtonText() {
        RecipeDefinition recipe = CraftAssistantClient.STORE.getQuickRecipe();
        return recipe == null ? "N: Назначить выбранный рецепт"
                : "N: " + (recipe.label().isBlank()
                ? recipe.output().getName().getString() : recipe.label());
    }

    private void updatePageButtons() {
        if (recipesTab != null) recipesTab.active = settingsPage;
        if (settingsTab != null) settingsTab.active = !settingsPage;
        if (previousButton != null) previousButton.active = listOffset > 0;
        if (nextButton != null) nextButton.active = listOffset < maxListOffset();
        updateActionButtons();
    }

    private int maxListOffset() {
        return Math.max(0, filteredIndices.size() - Math.max(1, visibleRows));
    }

    private void rebuildFilter() {
        filteredIndices.clear();
        String query = searchField == null ? "" : searchField.getText().trim().toLowerCase(Locale.ROOT);

        for (int i = 0; i < CraftAssistantClient.STORE.size(); i++) {
            RecipeDefinition recipe = CraftAssistantClient.STORE.get(i);
            String outputName = recipe.output().getName().getString();
            String haystack = (recipe.label() + " " + recipe.group() + " "
                    + recipe.level() + " " + outputName).toLowerCase(Locale.ROOT);
            if (query.isEmpty() || haystack.contains(query)) filteredIndices.add(i);
        }

        listOffset = Math.min(listOffset, maxListOffset());
        if (!filteredIndices.contains(selectedIndex)) {
            selectedIndex = filteredIndices.isEmpty() ? -1 : filteredIndices.get(0);
        }
        updatePageButtons();
    }

    private void updateActionButtons() {
        boolean hasSelection = CraftAssistantClient.STORE.get(selectedIndex) != null;
        if (saveButton != null) saveButton.active = true;
        if (deleteButton != null) deleteButton.active = hasSelection;
        if (startButton != null) {
            startButton.active = hasSelection && !CraftAssistantClient.AUTOMATION.isActive();
        }
        if (stopButton != null) stopButton.active = CraftAssistantClient.AUTOMATION.isActive();
    }

    private void selectRecipe(int index) {
        selectedIndex = index;
        setMessage("Выбран: " + selectedTitle(), 0xFFB8C7D9);
        updateActionButtons();
    }

    private String selectedTitle() {
        RecipeDefinition recipe = CraftAssistantClient.STORE.get(selectedIndex);
        if (recipe == null) return "нет рецепта";
        return recipe.label().isBlank() ? recipe.output().getName().getString() : recipe.label();
    }

    private boolean saveSettings() {
        RecipeDefinition recipe = CraftAssistantClient.STORE.get(selectedIndex);
        if (recipe == null) {
            setMessage("Сначала выбери рецепт на вкладке «Рецепты».", 0xFFFFCC66);
            return false;
        }

        int radius;
        int level;
        int delay;
        int burst;
        int sweeps;
        try {
            radius = Integer.parseInt(radiusField.getText());
            level = levelField.getText().isBlank() ? 0 : Integer.parseInt(levelField.getText());
            delay = Integer.parseInt(delayField.getText());
            burst = Integer.parseInt(burstField.getText());
            sweeps = Integer.parseInt(sweepsField.getText());
            if (radius < 1 || radius > 5 || level < 0 || delay < 0 || delay > 20
                    || burst < 1 || burst > 32 || sweeps < 1 || sweeps > 20) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException exception) {
            setMessage("Радиус 1–5, интервал 0–20, пакет 1–32, обходы 1–20.", 0xFFFF7777);
            return false;
        }

        CraftAssistantClient.STORE.setChestSearchRadius(radius);
        CraftAssistantClient.STORE.setActionDelayTicks(delay);
        CraftAssistantClient.STORE.setClickBurstSize(burst);
        CraftAssistantClient.STORE.setMaxContainerSweeps(sweeps);
        CraftAssistantClient.STORE.update(selectedIndex, labelField.getText(), groupField.getText(), level);
        setMessage("Сохранено. Интервал: " + delay + ", пакет: " + burst
                + ", полных обходов сундуков: " + sweeps + ".", 0xFF79D7A5);
        return true;
    }

    private void deleteSelected() {
        if (CraftAssistantClient.STORE.get(selectedIndex) == null) return;
        CraftAssistantClient.STORE.remove(selectedIndex);
        selectedIndex = CraftAssistantClient.STORE.size() == 0
                ? -1 : Math.min(selectedIndex, CraftAssistantClient.STORE.size() - 1);
        setMessage("Рецепт удалён.", 0xFFFFCC66);
        client.setScreen(new CraftAssistantScreen(false, selectedIndex, listOffset));
    }

    private void start() {
        RecipeDefinition recipe = CraftAssistantClient.STORE.get(selectedIndex);
        if (recipe == null) {
            setMessage("Выбери рецепт на вкладке «Рецепты».", 0xFFFFCC66);
            return;
        }

        int amount;
        try {
            amount = Integer.parseInt(amountField.getText());
            if (amount < 1 || amount > 1_000_000) throw new NumberFormatException();
        } catch (NumberFormatException exception) {
            setMessage("Количество должно быть от 1 до 1 000 000.", 0xFFFF7777);
            return;
        }

        if (!saveSettings()) return;
        // Get the exact selected object only after saving metadata. Do not resolve
        // this selection again by output item name: several recipes may share it.
        recipe = CraftAssistantClient.STORE.get(selectedIndex);
        CraftAssistantClient.AUTOMATION.arm(client, recipe, amount);
        setMessage("Запущен выбранный рецепт: " + recipe.label(), 0xFF79D7A5);
        updateActionButtons();
    }

    private void setMessage(String value, int color) {
        message = value;
        messageColor = color;
    }

    private boolean isInsideList(double mouseX, double mouseY) {
        int left = panelX + 7;
        int right = panelX + panelWidth - 7;
        int bottom = panelY + panelHeight - 47;
        return !settingsPage && mouseX >= left && mouseX <= right
                && mouseY >= listTop && mouseY <= bottom;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;

        if (button == 0 && isInsideList(mouseX, mouseY)) {
            int row = (int) ((mouseY - listTop) / ROW_HEIGHT);
            int visibleIndex = listOffset + row;
            if (row >= 0 && row < visibleRows && visibleIndex < filteredIndices.size()) {
                selectRecipe(filteredIndices.get(visibleIndex));
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (isInsideList(mouseX, mouseY)) {
            listOffset = Math.max(0, Math.min(maxListOffset(),
                    listOffset + (amount > 0 ? -2 : 2)));
            updatePageButtons();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, amount);
    }

    @Override
    public void tick() {
        super.tick();
        if (searchField != null) searchField.tick();
        if (labelField != null) labelField.tick();
        if (groupField != null) groupField.tick();
        if (levelField != null) levelField.tick();
        if (amountField != null) amountField.tick();
        if (radiusField != null) radiusField.tick();
        if (delayField != null) delayField.tick();
        if (burstField != null) burstField.tick();
        if (sweepsField != null) sweepsField.tick();
        updateActionButtons();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);

        int right = panelX + panelWidth;
        int bottom = panelY + panelHeight;
        context.fill(panelX - 1, panelY - 1, right + 1, bottom + 1, 0xFF080D14);
        context.fill(panelX, panelY, right, bottom, 0xF018222F);
        context.fill(panelX, panelY, right, panelY + 3, 0xFF56A6F5);

        context.drawTextWithShadow(textRenderer, "CRAFT ASSISTANT",
                panelX + 9, panelY + 7, 0xFFFFFFFF);

        String hotkeys = "G: меню  Num1: стоп  N: быстрый крафт";
        int hotkeyX = Math.max(panelX + 150, right - textRenderer.getWidth(hotkeys) - 9);
        if (hotkeyX + textRenderer.getWidth(hotkeys) < right - 4) {
            context.drawTextWithShadow(textRenderer, hotkeys, hotkeyX, panelY + 7, 0xFF9BAEC3);
        }

        if (!settingsPage) renderRecipePage(context, mouseX, mouseY);
        else renderSettingsPage(context);

        super.render(context, mouseX, mouseY, delta);
    }

    private void renderRecipePage(DrawContext context, int mouseX, int mouseY) {
        int innerX = panelX + 7;
        int innerWidth = panelWidth - 14;

        context.drawTextWithShadow(textRenderer, "МОИ РЕЦЕПТЫ",
                innerX + 2, panelY + 47, 0xFFEAF2FA);
        String count = filteredIndices.size() + " / " + CraftAssistantClient.STORE.size();
        context.drawTextWithShadow(textRenderer, count,
                panelX + panelWidth - textRenderer.getWidth(count) - 10,
                panelY + 47, 0xFF8297AC);

        for (int row = 0; row < visibleRows; row++) {
            int visibleIndex = listOffset + row;
            if (visibleIndex >= filteredIndices.size()) break;

            int recipeIndex = filteredIndices.get(visibleIndex);
            RecipeDefinition recipe = CraftAssistantClient.STORE.get(recipeIndex);
            int y = listTop + row * ROW_HEIGHT;
            boolean selected = recipeIndex == selectedIndex;
            boolean hovered = mouseX >= innerX && mouseX <= innerX + innerWidth
                    && mouseY >= y && mouseY < y + ROW_HEIGHT - 2;

            context.fill(innerX, y, innerX + innerWidth, y + ROW_HEIGHT - 2,
                    selected ? 0xFF24435F : hovered ? 0xFF1E2C3B : 0xFF111A25);
            if (selected) context.fill(innerX, y, innerX + 3, y + ROW_HEIGHT - 2, 0xFF56A6F5);

            ItemStack output = recipe.output();
            context.drawItem(output, innerX + 7, y + 5);
            String title = recipe.label().isBlank() ? output.getName().getString() : recipe.label();
            context.drawTextWithShadow(textRenderer,
                    textRenderer.trimToWidth(title, innerWidth - 44),
                    innerX + 30, y + 3, 0xFFEAF2FA);

            String details = recipe.group() + " · ур. " + recipe.level()
                    + " · выход ×" + output.getCount();
            context.drawTextWithShadow(textRenderer,
                    textRenderer.trimToWidth(details, innerWidth - 44),
                    innerX + 30, y + 15, 0xFF8FA3B8);
        }

        if (filteredIndices.isEmpty()) {
            context.drawCenteredTextWithShadow(textRenderer,
                    CraftAssistantClient.STORE.size() == 0 ? "Рецептов пока нет" : "Ничего не найдено",
                    panelX + panelWidth / 2, listTop + 18, 0xFF9BAEC3);
            context.drawCenteredTextWithShadow(textRenderer,
                    "Запиши предмет в верстаке клавишей R",
                    panelX + panelWidth / 2, listTop + 34, 0xFF73869A);
        }

        String pageText = filteredIndices.isEmpty() ? "0 рецептов" :
                (listOffset + 1) + "–" + Math.min(filteredIndices.size(), listOffset + visibleRows)
                        + " / " + filteredIndices.size();
        context.drawTextWithShadow(textRenderer, pageText,
                innerX + 70, panelY + panelHeight - 32, 0xFF8297AC);

        RecipeDefinition selected = CraftAssistantClient.STORE.get(selectedIndex);
        String chosen = selected == null ? "Не выбран" : "Выбран: " + selectedTitle();
        context.drawTextWithShadow(textRenderer,
                textRenderer.trimToWidth(chosen, innerWidth - 4),
                innerX + 2, panelY + panelHeight - 16, 0xFF79D7A5);
    }

    private void renderSettingsPage(DrawContext context) {
        int innerX = panelX + 7;
        int innerWidth = panelWidth - 14;
        int right = innerX + innerWidth;
        RecipeDefinition selected = CraftAssistantClient.STORE.get(selectedIndex);

        if (!settingsCompactHeight) {
            context.fill(innerX - 2, panelY + 43, right + 2, panelY + 68, 0x80111B28);
            if (selected != null) {
                ItemStack output = selected.output();
                context.drawItem(output, innerX + 1, panelY + 48);
                String title = selected.label().isBlank()
                        ? output.getName().getString() : selected.label();
                context.drawTextWithShadow(textRenderer,
                        textRenderer.trimToWidth(title + "  ·  выход ×" + output.getCount(), innerWidth - 28),
                        innerX + 24, panelY + 53, 0xFFFFFFFF);
            } else {
                context.drawTextWithShadow(textRenderer, "Сначала выбери рецепт на вкладке «Рецепты».",
                        innerX + 1, panelY + 53, 0xFFFFCC66);
            }
        }

        // Separate section backgrounds make the form easier to scan without
        // changing the clickable bounds of the underlying vanilla widgets.
        context.fill(innerX - 2, settingsNameLabelY - 3, right + 2,
                settingsGroupLabelY + 36, 0x50111A25);
        context.fill(innerX - 2, settingsActionLabelY - 3, right + 2,
                (settingsNarrow ? settingsExtraLabelY : settingsActionLabelY) + 37, 0x50111A25);

        context.drawTextWithShadow(textRenderer, "Название рецепта",
                innerX, settingsNameLabelY, 0xFFB7C7D8);
        context.drawTextWithShadow(textRenderer, "Группа",
                innerX, settingsGroupLabelY, 0xFFB7C7D8);
        context.drawTextWithShadow(textRenderer, "Уровень",
                innerX + groupFieldWidth + 7, settingsGroupLabelY, 0xFFB7C7D8);

        context.drawTextWithShadow(textRenderer, settingsTightWidth ? "Кол-во" : "Количество изделий",
                innerX, settingsActionLabelY, 0xFFB7C7D8);

        int controlsLabelY = settingsNarrow ? settingsExtraLabelY : settingsActionLabelY;
        int controlsX = settingsNarrow ? innerX : innerX + amountFieldWidth + 5;
        int radiusX = controlsX;
        int delayX = radiusX + radiusField.getWidth() + 5;
        int burstX = delayX + delayField.getWidth() + 5;
        int sweepsX = burstX + burstField.getWidth() + 5;

        context.drawTextWithShadow(textRenderer, "Радиус",
                radiusX, controlsLabelY, 0xFFB7C7D8);
        context.drawTextWithShadow(textRenderer, settingsTightWidth ? "Тики" : "Интервал",
                delayX, controlsLabelY, 0xFFB7C7D8);
        context.drawTextWithShadow(textRenderer, settingsTightWidth ? "К/тик" : "Кликов/тик",
                burstX, controlsLabelY, 0xFFB7C7D8);
        context.drawTextWithShadow(textRenderer, settingsTightWidth ? "Повт." : "Обходы",
                sweepsX, controlsLabelY, 0xFFB7C7D8);

        String status = "СТАТУС: " + CraftAssistantClient.AUTOMATION.status();
        context.fill(innerX - 2, settingsStatusY - 3, right + 2, settingsStatusY + 12, 0x50111A25);
        context.drawTextWithShadow(textRenderer,
                textRenderer.trimToWidth(status, innerWidth),
                innerX, settingsStatusY, 0xFF79D7A5);

        if (settingsShowMessage) {
            String diagnostic = CraftAssistantClient.AUTOMATION.lastError();
            String messageText = diagnostic.isBlank() ? message : diagnostic;
            int color = diagnostic.isBlank() ? messageColor : 0xFFFF9A83;
            context.drawTextWithShadow(textRenderer,
                    textRenderer.trimToWidth(messageText, innerWidth),
                    innerX, settingsMessageY, color);
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
