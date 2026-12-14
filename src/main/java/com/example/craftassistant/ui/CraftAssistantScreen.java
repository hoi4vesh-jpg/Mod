package com.example.craftassistant.ui;

import com.example.craftassistant.CraftAssistantClient;
import com.example.craftassistant.data.RecipeDefinition;
import com.example.craftassistant.data.ResourceSource;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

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
    private static final Identifier UI_FONT = new Identifier("minecraft", "uniform");

    private boolean settingsPage;
    private boolean quickPage;
    private int panelX;
    private int panelY;
    private int panelWidth;
    private int panelHeight;
    private int listTop;
    private int quickListWidth;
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
    private ButtonWidget quickTab;
    private ButtonWidget storageTab;
    private ButtonWidget quickRunButton;
    private ButtonWidget quickPlaceButton;
    private ButtonWidget quickAssignButton;
    private ButtonWidget previousButton;
    private ButtonWidget nextButton;
    private ButtonWidget saveButton;
    private ButtonWidget deleteButton;
    private ButtonWidget startButton;
    private ButtonWidget stopButton;
    private ButtonWidget autoSpeedButton;
    private ButtonWidget resourceSourceButton;
    private ButtonWidget supplyButton;
    private ButtonWidget quickBindButton;

    private String message = "Запиши рецепт в обычном верстаке клавишей R.";
    private int messageColor = 0xFFB8C7D9;

    public CraftAssistantScreen() {
        this(false, false, CraftAssistantClient.STORE.lastSelectedRecipeIndex(), 0);
    }

    private CraftAssistantScreen(boolean settingsPage, boolean quickPage,
                                 int selectedIndex, int listOffset) {
        super(Text.literal("Craft Assistant"));
        this.settingsPage = settingsPage;
        this.quickPage = quickPage;
        this.selectedIndex = selectedIndex;
        this.listOffset = listOffset;
    }

    private static Text uiText(String value) {
        return Text.literal(value).styled(style -> style.withFont(UI_FONT));
    }

    private void switchPage(boolean settings) {
        client.setScreen(new CraftAssistantScreen(settings, false, selectedIndex, listOffset));
    }

    private void switchQuickPage() {
        client.setScreen(new CraftAssistantScreen(false, true, selectedIndex, listOffset));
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
        int tabWidth = Math.max(1, (innerWidth - tabGap * 5) / 6);

        recipesTab = addDrawableChild(ButtonWidget.builder(uiText("РЕЦЕПТЫ"), button ->
                switchPage(false))
                .dimensions(innerX, tabY, tabWidth, 19).build());

        settingsTab = addDrawableChild(ButtonWidget.builder(uiText("АВТОКРАФТ"), button ->
                switchPage(true))
                .dimensions(innerX + tabWidth + tabGap, tabY, tabWidth, 19).build());

        quickTab = addDrawableChild(ButtonWidget.builder(uiText("КНИГА"), button ->
                switchQuickPage())
                .dimensions(innerX + (tabWidth + tabGap) * 2, tabY, tabWidth, 19).build());

        storageTab = addDrawableChild(ButtonWidget.builder(uiText("СКЛАД"),b->client.setScreen(new StorageScreen()))
                .dimensions(innerX + (tabWidth + tabGap) * 3, tabY, tabWidth,19).build());
        addDrawableChild(ButtonWidget.builder(uiText("ФЕРМА"),b->client.setScreen(new FarmScreen())).dimensions(innerX+(tabWidth+tabGap)*4,tabY,tabWidth,19).build());
        addDrawableChild(ButtonWidget.builder(uiText("СТРОЙКА"),b->client.setScreen(new BuildingScreen())).dimensions(innerX+(tabWidth+tabGap)*5,tabY,tabWidth,19).build());
        if (quickPage) initQuickPage(innerX, innerWidth);
        else if (settingsPage) initSettingsPage(innerX, innerWidth);
        else initRecipePage(innerX, innerWidth);

        updatePageButtons();
    }

    private void initQuickPage(int innerX, int innerWidth) {
        quickListWidth = Math.max(145, Math.min(270, innerWidth * 43 / 100));
        searchField = new TextFieldWidget(textRenderer, innerX, panelY + 58,
                quickListWidth, 19, Text.literal("Поиск серверных рецептов"));
        searchField.setMaxLength(80);
        searchField.setPlaceholder(Text.literal("Найти рецепт..."));
        searchField.setChangedListener(value -> {
            listOffset = 0;
            rebuildFilter();
        });
        addDrawableChild(searchField);

        listTop = panelY + 84;
        int listBottom = panelY + panelHeight - 55;
        visibleRows = Math.max(1, (listBottom - listTop) / ROW_HEIGHT);
        rebuildFilter();

        int footerY = panelY + panelHeight - 26;
        int gap = 4;
        int buttonWidth = Math.max(1, (innerWidth - gap * 2) / 3);
        quickPlaceButton = addDrawableChild(ButtonWidget.builder(
                uiText("Заполнить сетку"), button -> placeQuickSelected())
                .dimensions(innerX, footerY, buttonWidth, 20).build());
        quickAssignButton = addDrawableChild(ButtonWidget.builder(
                uiText("Назначить N"), button -> assignQuickSelected())
                .dimensions(innerX + buttonWidth + gap, footerY, buttonWidth, 20).build());
        quickRunButton = addDrawableChild(ButtonWidget.builder(
                uiText("▶ Запустить N"), button -> runQuickSelected())
                .dimensions(innerX + (buttonWidth + gap) * 2, footerY, buttonWidth, 20).build());
    }

    private void assignQuickSelected() {
        RecipeDefinition recipe = CraftAssistantClient.STORE.get(selectedIndex);
        if (recipe == null) {
            setMessage("Сначала выбери рецепт в списке.", 0xFFFFCC66);
            return;
        }
        CraftAssistantClient.STORE.setQuickRecipe(recipe);
        if (quickAssignButton != null) quickAssignButton.setMessage(uiText(quickBindButtonText()));
        setMessage("Назначено на N: " + selectedTitle(), 0xFF79D7A5);
    }

    private void placeQuickSelected() {
        if (CraftAssistantClient.SORTER.active()||CraftAssistantClient.FARM.hasJob()) { setMessage("Сначала останови сортировку.", 0xFFFFCC66); return; }
        RecipeDefinition recipe = CraftAssistantClient.STORE.get(selectedIndex);
        if (recipe == null) {
            setMessage("Сначала выбери рецепт в списке.", 0xFFFFCC66);
            return;
        }
        if (CraftAssistantClient.AUTOMATION.isActive()
                || CraftAssistantClient.QUICK_AUTOMATION.isActive()) {
            setMessage("Сначала останови текущую автоматизацию. Выкладка сетки запускается отдельно.", 0xFFFFCC66);
            return;
        }
        CraftAssistantClient.QUICK_AUTOMATION.armPlacement(client, recipe);
        setMessage("Выкладываю сохранённый рецепт: " + selectedTitle(), 0xFF79D7A5);
        updateActionButtons();
    }

    private void runQuickSelected() {
        if (CraftAssistantClient.SORTER.active()||CraftAssistantClient.FARM.hasJob()) { setMessage("Сначала останови сортировку.", 0xFFFFCC66); return; }
        RecipeDefinition recipe = CraftAssistantClient.STORE.get(selectedIndex);
        if (recipe == null) {
            setMessage("Сначала выбери рецепт в списке.", 0xFFFFCC66);
            return;
        }
        if (CraftAssistantClient.AUTOMATION.isActive()) {
            setMessage("Сначала останови основной автокрафт. Быстрый крафт независим.", 0xFFFFCC66);
            return;
        }
        if (CraftAssistantClient.QUICK_AUTOMATION.isActive()) {
            setMessage("Быстрый крафт уже выполняется. NumPad 1 — остановить.", 0xFFFFCC66);
            return;
        }
        CraftAssistantClient.STORE.setQuickRecipe(recipe);
        CraftAssistantClient.QUICK_AUTOMATION.armQuickCraft(client, recipe);
        setMessage("Отдельный быстрый крафт запущен: " + selectedTitle(), 0xFF79D7A5);
        updateActionButtons();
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

        deleteButton = addDrawableChild(ButtonWidget.builder(uiText("Удалить"), button -> deleteSelected())
                .dimensions(innerX + innerWidth - 80, footerY, 80, 19).build());
        rebuildFilter();
        int chosenRow = filteredIndices.indexOf(selectedIndex);
        if (chosenRow >= 0 && (chosenRow < listOffset || chosenRow >= listOffset + visibleRows))
            listOffset = Math.min(chosenRow, maxListOffset());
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
                innerWidth - 104, 20, Text.literal("Имя рецепта"));
        addDrawableChild(ButtonWidget.builder(uiText(CraftAssistantClient.STORE.isInterfaceHidden() ?
                "Интерфейс: выкл" : "Интерфейс: вкл"), button -> {
            CraftAssistantClient.toggleInterface(client);
            button.setMessage(uiText(CraftAssistantClient.STORE.isInterfaceHidden() ?
                    "Интерфейс: выкл" : "Интерфейс: вкл"));
        }).dimensions(innerX + innerWidth - 100, settingsNameLabelY + 13, 100, 20).build());
        labelField.setMaxLength(64);
        labelField.setPlaceholder(Text.literal("Понятное название рецепта"));
        if (selected != null) labelField.setText(selected.label());
        addDrawableChild(labelField);

        int levelWidth = Math.max(64, Math.min(112, innerWidth / 4));
        int chestWidth=Math.min(150,innerWidth/3);
        groupFieldWidth = Math.max(45, innerWidth - levelWidth - chestWidth - 2*gap);
        var pin=CraftAssistantClient.STORE.craftChest(com.example.craftassistant.storage.StorageConfig.scope(client),selected);
        String caption=pin==null?"Автопоиск":pin.toShortString();
        if(textRenderer.getWidth(caption)>chestWidth-8)caption=pin==null?"Авто":"Выбран";
        supplyButton=addDrawableChild(ButtonWidget.builder(uiText(caption),b->{
            if(selected==null)return;
            var fields=List.of(labelField,groupField,levelField,amountField,radiusField,delayField,burstField,sweepsField);
            var values=fields.stream().map(TextFieldWidget::getText).toList();
            client.setScreen(new CraftChestScreen(selected,()->{
                client.setScreen(this);
                var restored=List.of(labelField,groupField,levelField,amountField,radiusField,delayField,burstField,sweepsField);
                for(int i=0;i<restored.size();i++)restored.get(i).setText(values.get(i));
            }));
        }).dimensions(innerX+innerWidth-chestWidth,settingsGroupLabelY+13,chestWidth,20).build());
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
        int sourceWidth = Math.max(1, (innerWidth - 8) / (sideBySide ? 3 : 2));
        int autoWidth = sourceWidth;
        resourceSourceButton = addDrawableChild(ButtonWidget.builder(
                uiText(resourceSourceButtonText()), button -> {
                    CraftAssistantClient.STORE.toggleResourceSource();
                    CraftAssistantClient.AUTOMATION.resourceSourceChanged(client);
                    CraftAssistantClient.QUICK_AUTOMATION.resourceSourceChanged(client);
                    button.setMessage(uiText(resourceSourceButtonText()));
                    setMessage(switch (CraftAssistantClient.STORE.getResourceSource()) {
                        case PICKAXE -> "Только кирка; подход к сундукам не запускает сбор.";
                        case ALL -> "Сначала кирка, затем выбранный сундук или автопоиск.";
                        case CONTAINERS -> "Выбранный сундук или автопоиск контейнеров.";
                    }, 0xFF79D7A5);
                }).dimensions(innerX + autoWidth + 4, settingsAutoY, sourceWidth, 20).build());
        autoSpeedButton = addDrawableChild(ButtonWidget.builder(
                uiText(autoSpeedButtonText()), button -> {
                    boolean enabled = !CraftAssistantClient.STORE.isAutoSpeedEnabled();
                    CraftAssistantClient.STORE.setAutoSpeedEnabled(enabled);
                    autoSpeedButton.setMessage(uiText(autoSpeedButtonText()));
                    setMessage(enabled
                            ? "Автоскорость включена: темп меняется по отклику сервера."
                            : "Ручной режим: используются интервал и клики за тик.", 0xFFB8C7D9);
                }).dimensions(innerX, settingsAutoY, autoWidth, 20).build());

        int quickY = sideBySide ? settingsAutoY : settingsAutoY + 22;
        int quickX = sideBySide ? innerX + autoWidth + sourceWidth + 8 : innerX;
        int quickWidth = sideBySide ? innerWidth - autoWidth - sourceWidth - 8 : innerWidth;
        quickBindButton = addDrawableChild(ButtonWidget.builder(
                Text.literal(quickBindButtonText()), button -> {
                    RecipeDefinition selectedForQuick = CraftAssistantClient.STORE.get(selectedIndex);
                    if (selectedForQuick == null) {
                        setMessage("Сначала выбери рецепт, который нужно назначить на N.", 0xFFFFCC66);
                        return;
                    }
                    CraftAssistantClient.STORE.setQuickRecipe(selectedForQuick);
                    quickBindButton.setMessage(uiText(quickBindButtonText()));
                    setMessage("Быстрый рецепт N: " + selectedForQuick.label()
                            + ". Нажми N в игровом мире или у верстака.", 0xFF79D7A5);
                }).dimensions(quickX, quickY, quickWidth, 20).build());

        int buttonsTop = sideBySide ? settingsAutoY + 20 : settingsAutoY + 42;
        settingsStatusY = Math.min(buttonsTop + 6, settingsFooterY - 18);
        settingsMessageY = settingsStatusY + 12;
        settingsShowMessage = !settingsCompactHeight && settingsMessageY + 9 < settingsFooterY - 2;

        int buttonGap = 3;
        int buttonWidth = Math.max(1, (innerWidth - buttonGap * 2) / 3);

        saveButton = addDrawableChild(ButtonWidget.builder(uiText("Сохранить"), button -> saveSettings())
                .dimensions(innerX, settingsFooterY, buttonWidth, 20).build());

        startButton = addDrawableChild(ButtonWidget.builder(uiText("▶ Старт"), button -> start())
                .dimensions(innerX + buttonWidth + buttonGap, settingsFooterY, buttonWidth, 20).build());

        stopButton = addDrawableChild(ButtonWidget.builder(uiText("■ Стоп"),
                        button -> CraftAssistantClient.AUTOMATION.stop(client))
                .dimensions(innerX + (buttonWidth + buttonGap) * 2, settingsFooterY, buttonWidth, 20).build());

        updateActionButtons();
    }

    private static String resourceSourceButtonText() {
        return switch (CraftAssistantClient.STORE.getResourceSource()) {
            case CONTAINERS -> "Ресурсы: сундуки";
            case PICKAXE -> "Ресурсы: кирка";
            case ALL -> "Ресурсы: всё";
        };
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
        if (recipesTab != null) recipesTab.active = settingsPage || quickPage;
        if (settingsTab != null) settingsTab.active = !settingsPage;
        if (quickTab != null) quickTab.active = !quickPage;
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
        boolean anyAutomationActive = CraftAssistantClient.AUTOMATION.isActive()
                || CraftAssistantClient.QUICK_AUTOMATION.isActive();
        if (supplyButton != null) supplyButton.active=hasSelection&&!anyAutomationActive;
        if (startButton != null) {
            startButton.active = hasSelection && !anyAutomationActive;
        }
        if (stopButton != null) stopButton.active = CraftAssistantClient.AUTOMATION.isActive();
        if (quickAssignButton != null) quickAssignButton.active = hasSelection;
        if (quickRunButton != null) quickRunButton.active = hasSelection && !anyAutomationActive;
        if (quickPlaceButton != null) quickPlaceButton.active = hasSelection && !anyAutomationActive;
    }

    private void selectRecipe(int index) {
        selectedIndex = index;
        CraftAssistantClient.STORE.rememberSelectedRecipe(index);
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
                + ", повторных обходов при нехватке: " + sweeps + ".", 0xFF79D7A5);
        return true;
    }

    private void deleteSelected() {
        RecipeDefinition selected = CraftAssistantClient.STORE.get(selectedIndex);
        if (selected == null || client == null) return;
        if (CraftAssistantClient.AUTOMATION.isActive() || CraftAssistantClient.QUICK_AUTOMATION.isActive()) {
            setMessage("Останови автоматизацию перед удалением рецепта.", 0xFFFFCC66);
            return;
        }
        final int index = selectedIndex;
        client.setScreen(new net.minecraft.client.gui.screen.ConfirmScreen(confirmed -> {
            if (confirmed && CraftAssistantClient.STORE.get(index) == selected) {
                CraftAssistantClient.STORE.remove(index);
                selectedIndex = CraftAssistantClient.STORE.size() == 0
                        ? -1 : Math.min(index, CraftAssistantClient.STORE.size() - 1);
                CraftAssistantClient.STORE.rememberSelectedRecipe(selectedIndex);
            }
            client.setScreen(new CraftAssistantScreen(false, false, selectedIndex, listOffset));
        }, Text.literal("Удалить рецепт?"), Text.literal(selected.label())));
    }

    private void start() {
        if (CraftAssistantClient.SORTER.active()||CraftAssistantClient.FARM.hasJob()) { setMessage("Сначала останови сортировку.", 0xFFFFCC66); return; }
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
        int right = quickPage ? left + quickListWidth : panelX + panelWidth - 7;
        int bottom = panelY + panelHeight - 47;
        return !settingsPage && mouseX >= left && mouseX <= right
                && mouseY >= listTop && mouseY <= (quickPage ? panelY + panelHeight - 55 : bottom);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;

        if (button == 0 && isInsideList(mouseX, mouseY)) {
            int row = (int) ((mouseY - listTop) / ROW_HEIGHT);
            int visibleIndex = listOffset + row;
            if (row >= 0 && row < visibleRows && visibleIndex < filteredIndices.size()) {
                selectRecipe(filteredIndices.get(visibleIndex));
                // In the local recipe book, clicking the recipe itself performs
                // the same action as clicking a vanilla recipe-book entry:
                // fill all possible repetitions into the 3x3 grid immediately.
                if (quickPage) placeQuickSelected();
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

        context.drawTextWithShadow(textRenderer, uiText("CRAFT ASSISTANT"),
                panelX + 9, panelY + 7, 0xFFFFFFFF);

        String hotkeys = "G: меню  Num1: стоп  N: быстрый крафт";
        int hotkeyX = Math.max(panelX + 150, right - textRenderer.getWidth(hotkeys) - 9);
        if (hotkeyX + textRenderer.getWidth(hotkeys) < right - 4) {
            context.drawTextWithShadow(textRenderer, uiText(hotkeys), hotkeyX, panelY + 7, 0xFF9BAEC3);
        }

        if (quickPage) renderQuickPage(context, mouseX, mouseY);
        else if (settingsPage) renderSettingsPage(context);
        else renderRecipePage(context, mouseX, mouseY);

        super.render(context, mouseX, mouseY, delta);
        renderThemedButtons(context, mouseX, mouseY);
    }

    private void renderRecipePage(DrawContext context, int mouseX, int mouseY) {
        int innerX = panelX + 7;
        int innerWidth = panelWidth - 14;

        context.drawTextWithShadow(textRenderer, uiText("МОИ РЕЦЕПТЫ"),
                innerX + 2, panelY + 47, 0xFFEAF2FA);
        String count = filteredIndices.size() + " / " + CraftAssistantClient.STORE.size();
        context.drawTextWithShadow(textRenderer, uiText(count),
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
                    uiText(textRenderer.trimToWidth(title, innerWidth - 44)),
                    innerX + 30, y + 3, 0xFFEAF2FA);

            String details = recipe.group() + " · ур. " + recipe.level()
                    + " · выход ×" + output.getCount();
            context.drawTextWithShadow(textRenderer,
                    uiText(textRenderer.trimToWidth(details, innerWidth - 44)),
                    innerX + 30, y + 15, 0xFF8FA3B8);
        }

        if (filteredIndices.isEmpty()) {
            context.drawCenteredTextWithShadow(textRenderer,
                    uiText(CraftAssistantClient.STORE.size() == 0 ? "Рецептов пока нет" : "Ничего не найдено"),
                    panelX + panelWidth / 2, listTop + 18, 0xFF9BAEC3);
            context.drawCenteredTextWithShadow(textRenderer,
                    uiText("Запиши предмет в верстаке клавишей R"),
                    panelX + panelWidth / 2, listTop + 34, 0xFF73869A);
        }

        String pageText = filteredIndices.isEmpty() ? "0 рецептов" :
                (listOffset + 1) + "–" + Math.min(filteredIndices.size(), listOffset + visibleRows)
                        + " / " + filteredIndices.size();
        context.drawTextWithShadow(textRenderer, uiText(pageText),
                innerX + 70, panelY + panelHeight - 32, 0xFF8297AC);

        RecipeDefinition selected = CraftAssistantClient.STORE.get(selectedIndex);
        String chosen = selected == null ? "Не выбран" : "Выбран: " + selectedTitle();
        context.drawTextWithShadow(textRenderer,
                uiText(textRenderer.trimToWidth(chosen, innerWidth - 4)),
                innerX + 2, panelY + panelHeight - 16, 0xFF79D7A5);
    }

    private void renderQuickPage(DrawContext context, int mouseX, int mouseY) {
        int innerX = panelX + 7;
        int innerWidth = panelWidth - 14;
        int listRight = innerX + quickListWidth;
        int previewX = listRight + 10;
        int previewWidth = Math.max(1, innerWidth - quickListWidth - 10);
        int panelBottom = panelY + panelHeight - 54;

        context.drawTextWithShadow(textRenderer, uiText("МОИ СЕРВЕРНЫЕ РЕЦЕПТЫ"),
                innerX + 2, panelY + 47, 0xFFEAF2FA);
        String count = filteredIndices.size() + " / " + CraftAssistantClient.STORE.size();
        context.drawTextWithShadow(textRenderer, uiText(count),
                listRight - textRenderer.getWidth(count), panelY + 47, 0xFF8297AC);

        context.fill(innerX, panelY + 56, listRight, panelBottom, 0x80111A25);
        for (int row = 0; row < visibleRows; row++) {
            int visibleIndex = listOffset + row;
            if (visibleIndex >= filteredIndices.size()) break;

            int recipeIndex = filteredIndices.get(visibleIndex);
            RecipeDefinition recipe = CraftAssistantClient.STORE.get(recipeIndex);
            int y = listTop + row * ROW_HEIGHT;
            boolean selected = recipeIndex == selectedIndex;
            boolean hovered = mouseX >= innerX && mouseX <= listRight
                    && mouseY >= y && mouseY < y + ROW_HEIGHT - 2;

            context.fill(innerX + 2, y, listRight - 2, y + ROW_HEIGHT - 2,
                    selected ? 0xFF245B61 : hovered ? 0xFF1E3545 : 0xFF111A25);
            if (selected) context.fill(innerX + 2, y, innerX + 5, y + ROW_HEIGHT - 2, 0xFF67D6C7);

            ItemStack output = recipe.output();
            context.drawItem(output, innerX + 8, y + 5);
            String title = recipe.label().isBlank() ? output.getName().getString() : recipe.label();
            context.drawTextWithShadow(textRenderer,
                    uiText(textRenderer.trimToWidth(title, quickListWidth - 48)),
                    innerX + 31, y + 3, 0xFFEAF2FA);

            String details = "ур. " + recipe.level() + " · выход ×" + output.getCount()
                    + (CraftAssistantClient.STORE.isQuickRecipe(recipe) ? " · N" : "");
            context.drawTextWithShadow(textRenderer,
                    uiText(textRenderer.trimToWidth(details, quickListWidth - 48)),
                    innerX + 31, y + 15, 0xFF8FA3B8);
        }

        if (filteredIndices.isEmpty()) {
            context.drawCenteredTextWithShadow(textRenderer,
                    uiText(CraftAssistantClient.STORE.size() == 0 ? "Рецептов пока нет" : "Ничего не найдено"),
                    innerX + quickListWidth / 2, listTop + 18, 0xFF9BAEC3);
        }

        // Local server recipe book preview: the saved pattern is independent
        // from the vanilla recipe manager and is what the placement runner uses.
        context.fill(previewX, panelY + 56, previewX + previewWidth, panelBottom, 0x80111A25);
        RecipeDefinition recipe = CraftAssistantClient.STORE.get(selectedIndex);
        context.drawTextWithShadow(textRenderer, uiText("СОХРАНЁННАЯ СХЕМА 3×3"),
                previewX + 8, panelY + 64, 0xFF74CFC2);

        if (recipe != null) {
            ItemStack output = recipe.output();
            String title = recipe.label().isBlank()
                    ? output.getName().getString() : recipe.label();
            context.drawItem(output, previewX + 8, panelY + 79);
            context.drawTextWithShadow(textRenderer,
                    uiText(textRenderer.trimToWidth(title, previewWidth - 40)),
                    previewX + 30, panelY + 84, 0xFFEAF2FA);

            int cellGap = 3;
            int cellSize = Math.max(18, Math.min(27, (previewWidth - 30 - cellGap * 2) / 3));
            int gridWidth = cellSize * 3 + cellGap * 2;
            int gridX = previewX + Math.max(8, (previewWidth - gridWidth) / 2);
            int gridY = panelY + 112;
            for (int pos = 0; pos < 9; pos++) {
                int cellX = gridX + (pos % 3) * (cellSize + cellGap);
                int cellY = gridY + (pos / 3) * (cellSize + cellGap);
                context.fill(cellX, cellY, cellX + cellSize, cellY + cellSize, 0xFF263746);
                context.fill(cellX, cellY, cellX + cellSize, cellY + 1, 0xFF597387);
                ItemStack ingredient = com.example.craftassistant.data.SavedRecipeGrid.expectedAt(recipe, pos);
                if (!ingredient.isEmpty()) {
                    context.drawItem(ingredient, cellX + (cellSize - 16) / 2,
                            cellY + (cellSize - 16) / 2);
                }
            }

            int outputY = gridY + gridWidth + 12;
            context.drawTextWithShadow(textRenderer, uiText("ВЫХОД"),
                    previewX + 8, outputY, 0xFF9BAEC3);
            context.drawItem(output, previewX + 8, outputY + 12);
            context.drawTextWithShadow(textRenderer,
                    uiText(textRenderer.trimToWidth(output.getName().getString()
                            + " ×" + output.getCount(), previewWidth - 40)),
                    previewX + 30, outputY + 18, 0xFFEAF2FA);
        } else {
            context.drawCenteredTextWithShadow(textRenderer, uiText("Выбери рецепт слева"),
                    previewX + previewWidth / 2, panelY + 120, 0xFF9BAEC3);
        }

        String assigned = CraftAssistantClient.STORE.getQuickRecipe() == null
                ? "N не назначена" : "N → " + quickBindButtonText().substring(3);
        context.drawTextWithShadow(textRenderer,
                uiText(textRenderer.trimToWidth(assigned, previewWidth - 12)),
                previewX + 6, panelBottom - 24, 0xFF74CFC2);
        String status = CraftAssistantClient.QUICK_AUTOMATION.status();
        context.drawTextWithShadow(textRenderer,
                uiText(textRenderer.trimToWidth(status, previewWidth - 12)),
                previewX + 6, panelBottom - 12, 0xFF8FA3B8);
    }

    private void renderThemedButtons(DrawContext context, int mouseX, int mouseY) {
        drawThemedTab(context, recipesTab, !settingsPage && !quickPage, mouseX, mouseY);
        drawThemedTab(context, settingsTab, settingsPage, mouseX, mouseY);
        drawThemedTab(context, quickTab, quickPage, mouseX, mouseY);
        drawThemedTab(context, storageTab, false, mouseX, mouseY);
        drawThemedButton(context, previousButton, mouseX, mouseY, 0xFF29394A, 0xFF35536A, 0xFF456579);
        drawThemedButton(context, nextButton, mouseX, mouseY, 0xFF29394A, 0xFF35536A, 0xFF456579);
        drawThemedButton(context, saveButton, mouseX, mouseY, 0xFF245B7B, 0xFF2B79A3, 0xFF4A9CC3);
        drawThemedButton(context, deleteButton, mouseX, mouseY, 0xFF683C4C, 0xFF925065, 0xFFB36A7A);
        drawThemedButton(context, startButton, mouseX, mouseY, 0xFF20786D, 0xFF2A9A88, 0xFF58BDA6);
        drawThemedButton(context, stopButton, mouseX, mouseY, 0xFF713B45, 0xFF9B4A55, 0xFFC36D73);
        drawThemedButton(context, autoSpeedButton, mouseX, mouseY, 0xFF344A62, 0xFF456684, 0xFF5D87A5);
        drawThemedButton(context, resourceSourceButton, mouseX, mouseY, 0xFF31566C, 0xFF427A8D, 0xFF69A7B7);
        drawThemedButton(context, quickBindButton, mouseX, mouseY, 0xFF31566C, 0xFF427A8D, 0xFF69A7B7);
        drawThemedButton(context, quickPlaceButton, mouseX, mouseY, 0xFF31566C, 0xFF427A8D, 0xFF69A7B7);
        drawThemedButton(context, quickAssignButton, mouseX, mouseY, 0xFF31566C, 0xFF427A8D, 0xFF69A7B7);
        drawThemedButton(context, quickRunButton, mouseX, mouseY, 0xFF20786D, 0xFF2A9A88, 0xFF58BDA6);
    }

    private void drawThemedTab(DrawContext context, ButtonWidget button, boolean selected,
                               int mouseX, int mouseY) {
        if (button == null) return;
        int x = button.getX();
        int y = button.getY();
        int right = x + button.getWidth();
        int bottom = y + button.getHeight();
        boolean over = mouseX >= x && mouseX < right && mouseY >= y && mouseY < bottom;
        int color = selected ? 0xFF245E63 : over ? 0xFF34546C : 0xFF25394D;
        context.fill(x, y, right, bottom, color);
        context.fill(x, y, right, y + 2, selected ? 0xFF74D5C9 : 0xFF4B7084);
        context.drawCenteredTextWithShadow(textRenderer, button.getMessage(),
                x + button.getWidth() / 2, y + (button.getHeight() - 8) / 2, 0xFFF4FAFF);
    }

    private void drawThemedButton(DrawContext context, ButtonWidget button,
                                  int mouseX, int mouseY,
                                  int normal, int hovered, int activeColor) {
        if (button == null) return;
        int x = button.getX();
        int y = button.getY();
        int right = x + button.getWidth();
        int bottom = y + button.getHeight();
        boolean over = mouseX >= x && mouseX < right && mouseY >= y && mouseY < bottom;
        int color = !button.active ? 0xFF26313E : over ? hovered : normal;
        if (button.active && over) color = hovered;
        context.fill(x, y, right, bottom, color);
        context.fill(x, y, right, y + 2, button.active ? activeColor : 0xFF46515E);
        int textColor = button.active ? 0xFFF4FAFF : 0xFF8794A2;
        context.drawCenteredTextWithShadow(textRenderer, button.getMessage(),
                x + button.getWidth() / 2, y + (button.getHeight() - 8) / 2, textColor);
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
                        uiText(textRenderer.trimToWidth(title + "  ·  выход ×" + output.getCount(), innerWidth - 28)),
                        innerX + 24, panelY + 53, 0xFFFFFFFF);
            } else {
                context.drawTextWithShadow(textRenderer, uiText("Сначала выбери рецепт на вкладке «Рецепты»."),
                        innerX + 1, panelY + 53, 0xFFFFCC66);
            }
        }

        // Separate section backgrounds make the form easier to scan without
        // changing the clickable bounds of the underlying vanilla widgets.
        context.fill(innerX - 2, settingsNameLabelY - 3, right + 2,
                settingsGroupLabelY + 36, 0x50111A25);
        context.fill(innerX - 2, settingsActionLabelY - 3, right + 2,
                (settingsNarrow ? settingsExtraLabelY : settingsActionLabelY) + 37, 0x50111A25);

        context.drawTextWithShadow(textRenderer, uiText("Название рецепта"),
                innerX, settingsNameLabelY, 0xFFB7C7D8);
        context.drawTextWithShadow(textRenderer, uiText("Группа"),
                innerX, settingsGroupLabelY, 0xFFB7C7D8);
        context.drawTextWithShadow(textRenderer,uiText("Сундук"),supplyButton.getX(),settingsGroupLabelY,0xFFB7C7D8);
        context.drawTextWithShadow(textRenderer, uiText("Уровень"),
                innerX + groupFieldWidth + 7, settingsGroupLabelY, 0xFFB7C7D8);

        context.drawTextWithShadow(textRenderer, uiText(settingsTightWidth ? "Кол-во" : "Количество изделий"),
                innerX, settingsActionLabelY, 0xFFB7C7D8);

        int controlsLabelY = settingsNarrow ? settingsExtraLabelY : settingsActionLabelY;
        int controlsX = settingsNarrow ? innerX : innerX + amountFieldWidth + 5;
        int radiusX = controlsX;
        int delayX = radiusX + radiusField.getWidth() + 5;
        int burstX = delayX + delayField.getWidth() + 5;
        int sweepsX = burstX + burstField.getWidth() + 5;

        context.drawTextWithShadow(textRenderer, uiText("Радиус"),
                radiusX, controlsLabelY, 0xFFB7C7D8);
        context.drawTextWithShadow(textRenderer, uiText(settingsTightWidth ? "Тики" : "Интервал"),
                delayX, controlsLabelY, 0xFFB7C7D8);
        context.drawTextWithShadow(textRenderer, uiText(settingsTightWidth ? "К/тик" : "Кликов/тик"),
                burstX, controlsLabelY, 0xFFB7C7D8);
        context.drawTextWithShadow(textRenderer, uiText(settingsTightWidth ? "Повт." : "Обходы"),
                sweepsX, controlsLabelY, 0xFFB7C7D8);

        String status = "СТАТУС: " + CraftAssistantClient.AUTOMATION.status();
        context.fill(innerX - 2, settingsStatusY - 3, right + 2, settingsStatusY + 12, 0x50111A25);
        context.drawTextWithShadow(textRenderer,
                uiText(textRenderer.trimToWidth(status, innerWidth)),
                innerX, settingsStatusY, 0xFF79D7A5);

        if (settingsShowMessage) {
            String diagnostic = CraftAssistantClient.AUTOMATION.lastError();
            String messageText = diagnostic.isBlank() ? message : diagnostic;
            int color = diagnostic.isBlank() ? messageColor : 0xFFFF9A83;
            context.drawTextWithShadow(textRenderer,
                    uiText(textRenderer.trimToWidth(messageText, innerWidth)),
                    innerX, settingsMessageY, color);
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
