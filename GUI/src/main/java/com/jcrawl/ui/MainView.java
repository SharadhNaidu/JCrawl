package com.jcrawl.ui;

import com.jcrawl.model.CrawlConfig;
import com.jcrawl.model.CrawlStats;
import javafx.animation.FadeTransition;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import com.jcrawl.model.LogEntry;

import java.util.LinkedHashMap;
import java.util.Map;

public class MainView extends BorderPane {

    private final VBox sidebar;
    private final StackPane contentPane;
    private final Map<String, NavItem> navItems = new LinkedHashMap<>();
    private final Map<String, Node> views = new LinkedHashMap<>();
    private String activeView = "";

    private final CrawlConfig config;
    private final CrawlSetupView setupView;
    private final DashboardView dashboardView;
    private final SettingsView settingsView;
    private final LogView logView;
    private final SiteMapView siteMapView;
    private boolean crawlActive = false;

    private final ObservableList<LogEntry> sharedLogEntries = FXCollections.observableArrayList();

    public MainView() {
        getStyleClass().add("root");

        config = new CrawlConfig();

        sidebar = buildSidebar();
        contentPane = new StackPane();
        contentPane.getStyleClass().add("content-area");

        setLeft(sidebar);
        setCenter(contentPane);

        // Create views
        setupView = new CrawlSetupView(config);
        dashboardView = new DashboardView();
        settingsView = new SettingsView(config);
        logView = new LogView();
        siteMapView = new SiteMapView();

        // Wire dashboard to engine
        dashboardView.setConfig(config);
        dashboardView.setSharedLogEntries(sharedLogEntries);
        dashboardView.setSiteMapView(siteMapView);

        // Share log entries with LogView
        logView.setSharedEntries(sharedLogEntries);

        // Clear dummy data from LogView and SiteMapView
        logView.getEntries().clear();
        siteMapView.clear();

        // Wire setup "Start crawl" to switch to dashboard and trigger crawl
        setupView.setOnStartCrawl(url -> {
            crawlActive = true;
            dashboardView.getUrlField().setText(url);
            switchView("Dashboard");
            // Auto-trigger start
            dashboardView.getStartBtn().fire();
        });

        dashboardView.setOnCrawlStarted(() -> {
            crawlActive = true;
        });

        dashboardView.setOnCrawlCompleted(() -> {
            showCompletionDialog();
        });

        // Register views
        registerView("Setup", setupView);
        registerView("Dashboard", dashboardView);
        registerView("Site Map", siteMapView);
        registerView("Settings", settingsView);
        registerView("Log", logView);

        // Start with setup view
        switchView("Setup");

        // Keyboard shortcuts
        setupKeyboardShortcuts();
    }

    public CrawlConfig getConfig() { return config; }
    public DashboardView getDashboardView() { return dashboardView; }
    public SettingsView getSettingsView() { return settingsView; }
    public CrawlSetupView getSetupView() { return setupView; }
    public LogView getLogView() { return logView; }
    public SiteMapView getSiteMapView() { return siteMapView; }

    public void registerView(String name, Node view) {
        views.put(name, view);
    }

    public void switchView(String viewName) {
        // If clicking Dashboard nav and no crawl is active, show setup instead
        if (viewName.equals("Dashboard") && !crawlActive) {
            viewName = "Setup";
        }

        if (viewName.equals(activeView)) return;

        Node view = views.get(viewName);
        if (view == null) return;

        // Update nav highlight
        String navKey = viewName.equals("Setup") ? "Dashboard" : viewName;
        navItems.values().forEach(item -> item.setActive(false));
        NavItem item = navItems.get(navKey);
        if (item != null) item.setActive(true);

        // Fade transition
        String finalViewName = viewName;
        if (!contentPane.getChildren().isEmpty()) {
            Node current = contentPane.getChildren().get(0);
            FadeTransition fadeOut = new FadeTransition(Duration.millis(100), current);
            fadeOut.setFromValue(1.0);
            fadeOut.setToValue(0.0);
            fadeOut.setOnFinished(e -> {
                contentPane.getChildren().setAll(view);
                view.setOpacity(0);
                FadeTransition fadeIn = new FadeTransition(Duration.millis(200), view);
                fadeIn.setFromValue(0.0);
                fadeIn.setToValue(1.0);
                fadeIn.play();
            });
            fadeOut.play();
        } else {
            contentPane.getChildren().setAll(view);
            view.setOpacity(0);
            FadeTransition fadeIn = new FadeTransition(Duration.millis(200), view);
            fadeIn.setFromValue(0.0);
            fadeIn.setToValue(1.0);
            fadeIn.play();
        }

        activeView = finalViewName;
    }

    public void setCrawlActive(boolean active) {
        this.crawlActive = active;
    }

    private void setupKeyboardShortcuts() {
        sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene != null) {
                newScene.getAccelerators().put(
                        new KeyCodeCombination(KeyCode.DIGIT1, KeyCombination.CONTROL_DOWN),
                        () -> switchView("Dashboard")
                );
                newScene.getAccelerators().put(
                        new KeyCodeCombination(KeyCode.DIGIT2, KeyCombination.CONTROL_DOWN),
                        () -> switchView("Site Map")
                );
                newScene.getAccelerators().put(
                        new KeyCodeCombination(KeyCode.DIGIT3, KeyCombination.CONTROL_DOWN),
                        () -> switchView("Settings")
                );
                newScene.getAccelerators().put(
                        new KeyCodeCombination(KeyCode.DIGIT4, KeyCombination.CONTROL_DOWN),
                        () -> switchView("Log")
                );
                newScene.getAccelerators().put(
                        new KeyCodeCombination(KeyCode.L, KeyCombination.CONTROL_DOWN),
                        () -> {
                            switchView("Dashboard");
                            dashboardView.getUrlField().requestFocus();
                        }
                );
            }
        });
    }

    private void showCompletionDialog() {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("Crawl Complete");
        alert.setHeaderText("Crawl finished successfully");

        String content = String.format(
                "Output directory: %s",
                config.getOutputDir()
        );
        alert.setContentText(content);

        // Style the dialog to match dark theme
        DialogPane dialogPane = alert.getDialogPane();
        dialogPane.setStyle(
                "-fx-background-color: #ffffff;" +
                "-fx-font-family: 'Consolas', 'Courier New', monospace;"
        );
        dialogPane.lookup(".content.label").setStyle("-fx-text-fill: #000000;");
        dialogPane.lookup(".header-panel").setStyle(
                "-fx-background-color: #ffffff;" +
                "-fx-padding: 16;"
        );
        dialogPane.lookup(".header-panel .label").setStyle(
                "-fx-text-fill: #000000; -fx-font-size: 16px; -fx-font-weight: bold;"
        );

        alert.showAndWait();
    }

    private VBox buildSidebar() {
        VBox box = new VBox();
        box.getStyleClass().add("sidebar");
        box.setPrefWidth(180);
        box.setMinWidth(180);
        box.setMaxWidth(180);

        Label brand = new Label("JCrawl");
        brand.setStyle("-fx-font-size: 22px; -fx-font-weight: bold; -fx-text-fill: #000000;");
        brand.setPadding(new Insets(24, 16, 4, 20));

        box.getChildren().add(brand);

        addNavItem(box, "\u25CF", "Dashboard");
        addNavItem(box, "\u2630", "Site Map");
        addNavItem(box, "\u2699", "Settings");
        addNavItem(box, "\u2139", "Log");

        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);
        box.getChildren().add(spacer);

        return box;
    }

    private void addNavItem(VBox sidebar, String icon, String name) {
        NavItem item = new NavItem(icon, name);
        item.setOnMouseClicked(e -> switchView(name));
        navItems.put(name, item);
        sidebar.getChildren().add(item);
    }

    // --- Inner nav item widget ---

    private static class NavItem extends HBox {
        private final Label iconLabel;
        private final Label textLabel;

        NavItem(String icon, String text) {
            getStyleClass().add("nav-item");
            setAlignment(Pos.CENTER_LEFT);
            setSpacing(12);

            iconLabel = new Label(icon);
            iconLabel.getStyleClass().add("nav-icon");

            textLabel = new Label(text);
            textLabel.getStyleClass().add("nav-label");

            getChildren().addAll(iconLabel, textLabel);
        }

        void setActive(boolean active) {
            if (active) {
                if (!getStyleClass().contains("active")) {
                    getStyleClass().add("active");
                }
            } else {
                getStyleClass().remove("active");
            }
        }
    }
}
