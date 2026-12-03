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
 * Recipe library and automation control panel.
 * Designed for large recipe collections: search, wheel scrolling,
 * visible metadata and a separate details/action pane.
 */
public final class CraftAssistantScreen extends Screen {
    private static final int PANEL_WIDTH = 760;
    private static final int PANEL_HEIGHT = 420;
    private static final int LEFT_WIDTH = 266;
    private static final int VISIBLE_ROWS = 7;
    private static final int ROW_HEIGHT = 31;

    private int panelX;
    private int panelY;
    private int leftX;
    private int leftY;
    private int rightX;
    private int rightY;
    private int rightWidth;
    private int listTop;
    private int listBottom;
    private int listOffset;
    private int selectedIndex = -1;

    private final List<Integer> filteredIndices = new ArrayList<>();

    private TextFieldWidget searchField;
    private TextFieldWidget labelField;
    private TextFieldWidget groupField;
    private TextFieldWidget levelField;
    private TextFieldWidget amountField;

    private ButtonWidget previousButton;
    private ButtonWidget nextButton;
    private ButtonWidget saveButton;
    private ButtonWidget deleteButton;
    private ButtonWidget startButton;
    private ButtonWidget stopButton;

    private String localMessage = "Запиши рецепт в верстаке клавишей R или кнопкой над верстаком.";
    private int messageColor = 0xFFB8C7D9;

    public CraftAssistantScreen() {
        super(Text.literal("Craft Assistant"));
        selectedIndex = CraftAssistantClient.STORE.size() == 0
                ? -1 : CraftAssistantClient.STORE.size() - 1;
    }

    @Override
    protected void init() {
        panelX = Math.max(10, (width - PANEL_WIDTH) / 2);
        panelY = Math.max(10, (height - PANEL_HEIGHT) / 2);

        leftX = panelX + 14;
        leftY = panelY + 58;
        rightX = panelX + LEFT_WIDTH + 28;
        rightY = leftY;
        rightWidth = panelX + PANEL_WIDTH - 14 - rightX;

        listTop = panelY + 111;
        listBottom = panelY + 329;

        searchField = new TextFieldWidget(textRenderer,
                leftX + 10, panelY + 82, LEFT_WIDTH - 20, 20,
                Text.literal("Поиск рецептов"));
        searchField.setMaxLength(80);
        searchField.setChangedListener(value -> {
            listOffset = 0;
            rebuildFilter();
        });
        addDrawableChild(searchField);

        labelField = new TextFieldWidget(textRenderer,
                rightX + 14, panelY + 111, rightWidth - 28, 20,
                Text.literal("Название рецепта"));
        labelField.setMaxLength(64);
        addDrawableChild(labelField);

        groupField = new TextFieldWidget(textRenderer,
                rightX + 14, panelY + 168, Math.max(120, rightWidth - 174), 20,
                Text.literal("Группа"));
        groupField.setMaxLength(48);
        addDrawableChild(groupField);

        levelField = new TextFieldWidget(textRenderer,
                rightX + rightWidth - 146, panelY + 168, 132, 20,
                Text.literal("Уровень"));
        levelField.setMaxLength(8);
        levelField.setTextPredicate(value -> value.isEmpty() || value.matches("\\d{0,6}"));
        addDrawableChild(levelField);

        amountField = new TextFieldWidget(textRenderer,
                rightX + 14, panelY + 224, 142, 20,
                Text.literal("Количество"));
        amountField.setMaxLength(10);
        amountField.setText("1");
        amountField.setTextPredicate(value -> value.isEmpty() || value.matches("\\d{0,9}"));
        addDrawableChild(amountField);

        previousButton = addDrawableChild(ButtonWidget.builder(Text.literal("‹"), button -> {
            listOffset = Math.max(0, listOffset - VISIBLE_ROWS);
            updateListButtons();
        }).dimensions(leftX + 10, panelY + 337, 28, 20).build());

        nextButton = addDrawableChild(ButtonWidget.builder(Text.literal("›"), button -> {
            listOffset = Math.min(maxListOffset(), listOffset + VISIBLE_ROWS);
            updateListButtons();
        }).dimensions(leftX + 44, panelY + 337, 28, 20).build());

        saveButton = addDrawableChild(ButtonWidget.builder(Text.literal("Сохранить"), button -> saveMetadata())
                .dimensions(rightX + 14, panelY + 278, 112, 22).build());
        deleteButton = addDrawableChild(ButtonWidget.builder(Text.literal("Удалить"), button -> deleteSelected())
                .dimensions(rightX + 134, panelY + 278, 100, 22).build());

        int actionWidth = Math.min(164, (rightWidth - 42) / 2);
        startButton = addDrawableChild(ButtonWidget.builder(Text.literal("▶  НАЧАТЬ"), button -> start())
                .dimensions(rightX + 14, panelY + 316, actionWidth, 25).build());
        stopButton = addDrawableChild(ButtonWidget.builder(Text.literal("■  ОСТАНОВИТЬ"), button ->
                        CraftAssistantClient.AUTOMATION.stop(client))
                .dimensions(rightX + 24 + actionWidth, panelY + 316, actionWidth, 25).build());

        rebuildFilter();
        loadSelectedFields();
        updateListButtons();
        updateActionButtons();
    }

    private void rebuildFilter() {
        filteredIndices.clear();
        String query = searchField == null ? "" : searchField.getText().trim().toLowerCase(Locale.ROOT);
        for (int i = 0; i < CraftAssistantClient.STORE.size(); i++) {
            RecipeDefinition recipe = CraftAssistantClient.STORE.get(i);
            if (recipe == null) continue;
            String name = recipe.output().getName().getString();
            String haystack = (recipe.label() + " " + recipe.group() + " "
                    + recipe.level() + " " + name).toLowerCase(Locale.ROOT);
            if (query.isEmpty() || haystack.contains(query)) filteredIndices.add(i);
        }

        listOffset = Math.min(listOffset, maxListOffset());
        if (!filteredIndices.contains(selectedIndex)) {
            selectedIndex = filteredIndices.isEmpty() ? -1 : filteredIndices.get(0);
            if (labelField != null) loadSelectedFields();
        }
        updateListButtons();
    }

    private int maxListOffset() {
        return Math.max(0, filteredIndices.size() - VISIBLE_ROWS);
    }

    private void updateListButtons() {
        if (previousButton != null) previousButton.active = listOffset > 0;
        if (nextButton != null) nextButton.active = listOffset < maxListOffset();
    }

    private void updateActionButtons() {
        boolean hasSelection = CraftAssistantClient.STORE.get(selectedIndex) != null;
        if (saveButton != null) saveButton.active = hasSelection;
        if (deleteButton != null) deleteButton.active = hasSelection;
        if (startButton != null) startButton.active = hasSelection && !CraftAssistantClient.AUTOMATION.isActive();
        if (stopButton != null) stopButton.active = CraftAssistantClient.AUTOMATION.isActive();
    }

    private void selectRecipe(int index) {
        if (index < 0 || index >= CraftAssistantClient.STORE.size()) return;
        selectedIndex = index;
        localMessage = "Выбран рецепт. Настрой параметры справа и нажми «Начать».";
        messageColor = 0xFFB8C7D9;
        loadSelectedFields();
        updateActionButtons();
    }

    private void loadSelectedFields() {
        RecipeDefinition recipe = CraftAssistantClient.STORE.get(selectedIndex);
        if (labelField == null) return;
        if (recipe == null) {
            labelField.setText("");
            groupField.setText("default");
            levelField.setText("0");
            return;
        }
        labelField.setText(recipe.label());
        groupField.setText(recipe.group());
        levelField.setText(Integer.toString(recipe.level()));
    }

    private void saveMetadata() {
        RecipeDefinition recipe = CraftAssistantClient.STORE.get(selectedIndex);
        if (recipe == null) {
            showMessage("Сначала запиши рецепт на верстаке.", 0xFFFFCC66);
            return;
        }

        int level;
        try {
            level = levelField.getText().isBlank() ? 0 : Integer.parseInt(levelField.getText());
        } catch (NumberFormatException exception) {
            showMessage("Уровень должен быть целым числом.", 0xFFFF7777);
            return;
        }

        CraftAssistantClient.STORE.update(selectedIndex,
                labelField.getText(), groupField.getText(), level);
        rebuildFilter();
        showMessage("Изменения сохранены в библиотеке рецептов.", 0xFF79D7A5);
        updateActionButtons();
    }

    private void deleteSelected() {
        if (CraftAssistantClient.STORE.get(selectedIndex) == null) return;
        CraftAssistantClient.STORE.remove(selectedIndex);
        selectedIndex = CraftAssistantClient.STORE.size() == 0
                ? -1 : Math.min(selectedIndex, CraftAssistantClient.STORE.size() - 1);
        rebuildFilter();
        loadSelectedFields();
        showMessage("Рецепт удалён.", 0xFFFFCC66);
        updateActionButtons();
    }

    private void start() {
        RecipeDefinition recipe = CraftAssistantClient.STORE.get(selectedIndex);
        if (recipe == null) {
            showMessage("Выбери рецепт в списке слева.", 0xFFFFCC66);
            return;
        }

        int amount;
        try {
            amount = Integer.parseInt(amountField.getText());
            if (amount < 1 || amount > 1_000_000) throw new NumberFormatException();
        } catch (NumberFormatException exception) {
            showMessage("Количество должно быть от 1 до 1 000 000.", 0xFFFF7777);
            return;
        }

        saveMetadata();
        recipe = CraftAssistantClient.STORE.get(selectedIndex);
        if (recipe != null) {
            CraftAssistantClient.AUTOMATION.arm(client, recipe, amount);
            showMessage("План передан автоматизатору. Открой обычный верстак с пустой сеткой 3×3.", 0xFF79D7A5);
        }
        updateActionButtons();
    }

    private void showMessage(String message, int color) {
        localMessage = message;
        messageColor = color;
    }

    private boolean isInsideList(double mouseX, double mouseY) {
        return mouseX >= leftX + 6 && mouseX <= leftX + LEFT_WIDTH - 6
                && mouseY >= listTop && mouseY <= listBottom;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (button == 0 && isInsideList(mouseX, mouseY)) {
            int row = (int) ((mouseY - listTop) / ROW_HEIGHT);
            int indexInFiltered = listOffset + row;
            if (row >= 0 && row < VISIBLE_ROWS && indexInFiltered < filteredIndices.size()) {
                selectRecipe(filteredIndices.get(indexInFiltered));
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (isInsideList(mouseX, mouseY)) {
            int direction = amount > 0 ? -2 : 2;
            listOffset = Math.max(0, Math.min(maxListOffset(), listOffset + direction));
            updateListButtons();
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
        updateActionButtons();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);

        int panelRight = panelX + PANEL_WIDTH;
        int panelBottom = panelY + PANEL_HEIGHT;

        // Outer frame and two work areas.
        context.fill(panelX - 2, panelY - 2, panelRight + 2, panelBottom + 2, 0xFF080D14);
        context.fill(panelX, panelY, panelRight, panelBottom, 0xF018222F);
        context.fill(panelX, panelY, panelRight, panelY + 3, 0xFF56A6F5);
        context.fill(leftX, leftY, leftX + LEFT_WIDTH, panelBottom - 14, 0xFF111A25);
        context.fill(rightX, rightY, panelRight - 14, panelBottom - 14, 0xFF111A25);

        context.drawTextWithShadow(textRenderer, "CRAFT ASSISTANT", panelX + 16, panelY + 13, 0xFFFFFFFF);
        context.drawTextWithShadow(textRenderer,
                "Библиотека рецептов  •  Автоматизация крафта",
                panelX + 16, panelY + 31, 0xFF9BAEC3);
        context.drawTextWithShadow(textRenderer,
                "G — меню     R — запись на верстаке     H — аварийная остановка",
                panelX + PANEL_WIDTH - 350, panelY + 20, 0xFF9BAEC3);

        context.drawTextWithShadow(textRenderer, "МОИ РЕЦЕПТЫ", leftX + 10, panelY + 67, 0xFFEAF2FA);
        context.drawTextWithShadow(textRenderer,
                filteredIndices.size() + " из " + CraftAssistantClient.STORE.size(),
                leftX + LEFT_WIDTH - 58, panelY + 67, 0xFF7F93A9);

        context.drawTextWithShadow(textRenderer, "НАСТРОЙКИ И ЗАПУСК", rightX + 14, panelY + 68, 0xFFEAF2FA);

        // Recipe library rows; they are clickable and scroll with the mouse wheel.
        for (int row = 0; row < VISIBLE_ROWS; row++) {
            int visibleIndex = listOffset + row;
            if (visibleIndex >= filteredIndices.size()) break;

            int recipeIndex = filteredIndices.get(visibleIndex);
            RecipeDefinition recipe = CraftAssistantClient.STORE.get(recipeIndex);
            if (recipe == null) continue;

            int y = listTop + row * ROW_HEIGHT;
            boolean selected = recipeIndex == selectedIndex;
            boolean hovered = mouseX >= leftX + 6 && mouseX <= leftX + LEFT_WIDTH - 6
                    && mouseY >= y && mouseY < y + ROW_HEIGHT - 2;
            int background = selected ? 0xFF24435F : hovered ? 0xFF1E2C3B : 0xFF17222E;
            context.fill(leftX + 7, y, leftX + LEFT_WIDTH - 7, y + ROW_HEIGHT - 2, background);
            if (selected) context.fill(leftX + 7, y, leftX + 10, y + ROW_HEIGHT - 2, 0xFF56A6F5);

            ItemStack output = recipe.output();
            context.drawItem(output, leftX + 14, y + 6);
            String label = recipe.label().isBlank()
                    ? output.getName().getString() : recipe.label();
            context.drawTextWithShadow(textRenderer,
                    textRenderer.trimToWidth(label, LEFT_WIDTH - 72),
                    leftX + 39, y + 4, 0xFFEAF2FA);
            String details = recipe.group() + "  •  ур. " + recipe.level()
                    + "  •  выход ×" + output.getCount();
            context.drawTextWithShadow(textRenderer,
                    textRenderer.trimToWidth(details, LEFT_WIDTH - 56),
                    leftX + 39, y + 17, 0xFF8FA3B8);
        }

        if (filteredIndices.isEmpty()) {
            context.drawCenteredTextWithShadow(textRenderer,
                    CraftAssistantClient.STORE.size() == 0
                            ? "Пока нет сохранённых рецептов"
                            : "По запросу ничего не найдено",
                    leftX + LEFT_WIDTH / 2, listTop + 72, 0xFF9BAEC3);
            context.drawCenteredTextWithShadow(textRenderer,
                    "Открой верстак и нажми R",
                    leftX + LEFT_WIDTH / 2, listTop + 89, 0xFF73869A);
        }

        context.drawTextWithShadow(textRenderer, "Название / понятная метка", rightX + 14, panelY + 96, 0xFF9BAEC3);
        context.drawTextWithShadow(textRenderer, "Группа", rightX + 14, panelY + 153, 0xFF9BAEC3);
        context.drawTextWithShadow(textRenderer, "Уровень", rightX + rightWidth - 146, panelY + 153, 0xFF9BAEC3);
        context.drawTextWithShadow(textRenderer, "Сколько предметов создать", rightX + 14, panelY + 209, 0xFF9BAEC3);

        RecipeDefinition selected = CraftAssistantClient.STORE.get(selectedIndex);
        if (selected != null) {
            ItemStack output = selected.output();
            context.drawItem(output, rightX + 15, panelY + 75);
            context.drawTextWithShadow(textRenderer,
                    textRenderer.trimToWidth(output.getName().getString(), rightWidth - 58),
                    rightX + 38, panelY + 79, 0xFFFFFFFF);
        } else {
            context.drawTextWithShadow(textRenderer,
                    "Выбери рецепт слева или запиши новый на верстаке.",
                    rightX + 14, panelY + 79, 0xFF9BAEC3);
        }

        context.drawTextWithShadow(textRenderer,
                "Как добавить рецепт: открой обычный верстак → разложи ингредиенты",
                rightX + 14, panelY + 253, 0xFF9BAEC3);
        context.drawTextWithShadow(textRenderer,
                "→ дождись результата → нажми R или «Записать рецепт» над верстаком.",
                rightX + 14, panelY + 266, 0xFF9BAEC3);

        int statusY = panelY + 366;
        context.drawTextWithShadow(textRenderer,
                "Прокрутка списка: колесо мыши  •  Страница: " +
                        (filteredIndices.isEmpty() ? 0 : (listOffset / VISIBLE_ROWS + 1)) + "/" +
                        Math.max(1, (filteredIndices.size() + VISIBLE_ROWS - 1) / VISIBLE_ROWS),
                leftX + 10, panelY + 365, 0xFF73869A);

        String status = CraftAssistantClient.AUTOMATION.status();
        context.drawTextWithShadow(textRenderer,
                "СТАТУС: " + status,
                rightX + 14, statusY, 0xFF79D7A5);
        context.drawTextWithShadow(textRenderer,
                textRenderer.trimToWidth(localMessage, rightWidth - 28),
                rightX + 14, statusY + 16, messageColor);

        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
