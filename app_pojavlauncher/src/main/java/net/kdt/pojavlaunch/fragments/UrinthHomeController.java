package net.kdt.pojavlaunch.fragments;

import net.kdt.pojavlaunch.downloads.DownloadCategory;
import net.kdt.pojavlaunch.downloads.ui.DownloadsFragment;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import net.kdt.pojavlaunch.LauncherActivity;
import net.kdt.pojavlaunch.PojavApplication;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.authenticator.accounts.Account;
import net.kdt.pojavlaunch.authenticator.accounts.Accounts;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.extra.ExtraListener;
import net.kdt.pojavlaunch.game.renderer.PerformanceMobileGluesGuard;
import net.kdt.pojavlaunch.game.renderer.PerformanceStatus;
import net.kdt.pojavlaunch.game.renderer.RendererApiPolicy;
import net.kdt.pojavlaunch.game.renderer.RendererCache;
import net.kdt.pojavlaunch.home.HomeActivityLog;
import net.kdt.pojavlaunch.home.HomeFacts;
import net.kdt.pojavlaunch.home.InstallationLabels;
import net.kdt.pojavlaunch.instances.DisplayInstance;
import net.kdt.pojavlaunch.instances.Instance;
import net.kdt.pojavlaunch.instances.InstanceIconProvider;
import net.kdt.pojavlaunch.instances.Instances;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.prefs.screens.AccentShades;
import net.kdt.pojavlaunch.prefs.screens.LauncherPreferenceFragment;
import net.kdt.pojavlaunch.prefs.screens.SettingsStyle;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import git.artdeell.mojo.R;

/**
 * Drives the UrinthUltra home screen (view_urinth_home.xml). Every control calls the same
 * launcher code as the rest of the app: Play sets the instance and fires LAUNCH_GAME, the editor,
 * settings and browsers open in the centre host, and account changes use Accounts.
 */
public final class UrinthHomeController {
    /** The activity card lists the latest few entries; it scrolls when they do not all fit. */
    private static final int MAX_HOME_ACTIVITY = 5;

    private final FragmentActivity activity;
    private final MainMenuFragment host;
    private final Context context;
    private final View root;

    private final View sidebar;
    private final View heroCard;
    private final View installationsCard;
    private final View activityCard;
    private final TextView statusText;
    private final View statusDot;
    private final TextView playButton;
    private final TextView lastPlayedName;
    private final TextView brand;
    private final TextView accountName;
    private final TextView accountStatus;
    private final ImageView accountAvatar;
    private final LinearLayout installationsList;
    private final TextView installationsEmpty;
    private final TextView installationsCount;
    private final LinearLayout activityList;
    private final TextView activityEmpty;
    private final View perfPanel;
    private final ImageView perfIcon;
    private final TextView perfState;
    private final TextView perfRendererValue;
    private final TextView perfRendererNote;
    private final TextView perfMemoryValue;

    private List<DisplayInstance> instances = new ArrayList<>();
    private List<HomeActivityLog.Entry> activityEntries = new ArrayList<>();
    /** Null until the first read has finished; the renderer line stays empty until then. */
    private PerformanceStatus performanceStatus;
    private Account currentAccount;
    private Account[] savedAccounts = new Account[0];
    private Bitmap avatar;
    private boolean released;
    /** True once the first read of accounts, installations and activity has been shown. */
    private boolean loaded;
    /** The sidebar categories, in the same order as the layout, for the active-highlight. */
    private final View navHome, navNews, navInstallations, navSettings;

    private final ExtraListener<Boolean> accountRefreshListener = (key, value) -> {
        refresh();
        return false;
    };

    public UrinthHomeController(FragmentActivity activity, MainMenuFragment host, View root) {
        this.activity = activity;
        this.host = host;
        this.context = root.getContext();
        this.root = root;

        sidebar = root.findViewById(R.id.urinth_sidebar);
        heroCard = root.findViewById(R.id.urinth_hero_card);
        installationsCard = root.findViewById(R.id.urinth_installations_card);
        activityCard = root.findViewById(R.id.urinth_activity_card);
        statusText = root.findViewById(R.id.urinth_status_text);
        statusDot = root.findViewById(R.id.urinth_status_dot);
        playButton = root.findViewById(R.id.urinth_play);
        lastPlayedName = root.findViewById(R.id.urinth_last_played_name);
        brand = root.findViewById(R.id.urinth_brand);
        accountName = root.findViewById(R.id.urinth_account_name);
        accountStatus = root.findViewById(R.id.urinth_account_status);
        accountAvatar = root.findViewById(R.id.urinth_account_avatar);
        installationsList = root.findViewById(R.id.urinth_installations_list);
        installationsEmpty = root.findViewById(R.id.urinth_installations_empty);
        installationsCount = root.findViewById(R.id.urinth_installations_count);
        activityList = root.findViewById(R.id.urinth_activity_list);
        activityEmpty = root.findViewById(R.id.urinth_activity_empty);
        perfPanel = root.findViewById(R.id.urinth_perf_panel);
        perfIcon = root.findViewById(R.id.urinth_perf_icon);
        perfState = root.findViewById(R.id.urinth_perf_state);
        perfRendererValue = root.findViewById(R.id.urinth_perf_renderer_value);
        perfRendererNote = root.findViewById(R.id.urinth_perf_renderer_note);
        perfMemoryValue = root.findViewById(R.id.urinth_perf_memory_value);
        navHome = root.findViewById(R.id.urinth_nav_home);
        navNews = root.findViewById(R.id.urinth_nav_news);
        navInstallations = root.findViewById(R.id.urinth_nav_installations);
        navSettings = root.findViewById(R.id.urinth_nav_settings);

        ImageView heroImage = root.findViewById(R.id.urinth_hero_image);
        setPhoto(heroImage, "urinth_photo_hero");
        UrinthHomeTheme.cropHero(heroImage);
        UrinthHomeTheme.fitHeroControls(heroCard, playButton, lastPlayedName);

        applyAccent();
        setActiveNav(navHome);
        renderPerformance();
        bindActions(root);
        playEntrance();
        ExtraCore.addExtraListener(ExtraConstants.REFRESH_ACCOUNT_SPINNER, accountRefreshListener);
        HomeActivityLog.recordLauncherUpdateIfNeeded(context);
        refresh();
    }

    /** Stop listening when the home screen goes away. */
    public void release() {
        released = true;
        ExtraCore.removeExtraListenerFromValue(ExtraConstants.REFRESH_ACCOUNT_SPINNER, accountRefreshListener);
    }

    /** The home screen has no music and no background animation any more; kept so the host can still call them. */
    public void pauseMusic() {}

    public void resumeMusic() {}

    /** The accent colour chosen under Settings > Appearance. */
    private int accent() {
        return SettingsStyle.accentColor(LauncherPreferences.DEFAULT_PREF);
    }

    private int color(int res) {
        return ContextCompat.getColor(context, res);
    }

    /** Colours the accent parts of the page. Runs again when the page comes back from Settings. */
    private void applyAccent() {
        int accent = accent();
        UrinthHomeTheme.apply(root, accent);
        colourUltra(brand, accent);
    }

    /**
     * The parts of the page appear one after another with a short fade and rise. Skipped with "Reduce
     * motion", which also removes the press animation of the controls.
     */
    private void playEntrance() {
        if (UrinthMotion.reduced()) {
            UrinthMotion.removePressFeedback(playButton, root.findViewById(R.id.urinth_last_played_btn),
                    root.findViewById(R.id.urinth_explore_worlds), root.findViewById(R.id.urinth_account_card),
                    navHome, navNews, navInstallations, navSettings);
            return;
        }
        float density = context.getResources().getDisplayMetrics().density;
        View[] parts = {sidebar, heroCard, perfPanel, installationsCard, activityCard};
        UrinthMotion.enter(parts[0], 0, -10 * density, 0f);
        for (int i = 1; i < parts.length; i++) {
            UrinthMotion.enter(parts[i], i, 0f, 10 * density);
        }
        UrinthMotion.settleAfter(root, parts.length, parts);
    }

    private void bindActions(View root) {
        root.findViewById(R.id.urinth_menu_btn).setOnClickListener(v ->
                sidebar.setVisibility(sidebar.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));

        root.findViewById(R.id.urinth_account_card).setOnClickListener(v -> showAccountPicker());

        // Home closes any screen opened over the page; the page itself is always the home screen.
        navHome.setOnClickListener(v -> {
            if (host != null) host.closeCenterContent();
            markHomeActive();
        });
        // "Installations" is the entry point for creating a new one (pick Vanilla/a loader);
        // managing an existing installation happens from its row on the home card below.
        navInstallations.setOnClickListener(v -> openCreateInstallation());
        root.findViewById(R.id.urinth_installations_new).setOnClickListener(v -> openCreateInstallation());
        // Downloads (mods, packs, shaders, modpacks...); its Servers tab is where the servers list lives.
        navNews.setOnClickListener(v -> openDownloads(DownloadCategory.MODS, navNews));
        navSettings.setOnClickListener(v -> {
            setActiveNav(navSettings);
            openSettings();
        });

        playButton.setOnClickListener(v -> launch(pickPlayTarget()));
        root.findViewById(R.id.urinth_last_played_btn).setOnClickListener(this::showLastPlayedMenu);
        root.findViewById(R.id.urinth_explore_worlds).setOnClickListener(v -> openBrowser("world"));
    }

    /** Highlights the given sidebar category and un-highlights the rest (their colours follow the selected state). */
    private void setActiveNav(View active) {
        View[] all = {navHome, navNews, navInstallations, navSettings};
        for (View item : all) {
            if (item != null) item.setSelected(item == active);
        }
    }

    /** Moves the sidebar highlight back to Home, e.g. once a screen opened over the page closes. */
    public void markHomeActive() {
        setActiveNav(navHome);
        // The accent may have been changed in Settings in the meantime.
        applyAccent();
        if (loaded) renderActivity();
    }

    /** Reads accounts, instances, activity and the renderer state off the UI thread, then updates the screen. */
    public void refresh() {
        if (released) return;
        PojavApplication.sExecutorService.execute(() -> {
            Account account = null;
            Account[] accounts = new Account[0];
            try {
                account = Accounts.getCurrent();
                accounts = Accounts.load().accounts.toArray(new Account[0]);
            } catch (Exception ignored) {
                // Account storage can be unavailable; the card then shows "Not signed in".
            }
            Bitmap face = null;
            if (account != null) {
                try {
                    face = account.getSkinFace();
                } catch (RuntimeException ignored) {
                    // Keep the default avatar.
                }
            }
            List<DisplayInstance> loaded = new ArrayList<>();
            try {
                loaded.addAll(Instances.loadDisplay().list);
            } catch (Exception ignored) {
                // Keep the screen usable if the instance folder is unavailable.
            }
            final PerformanceStatus status = readPerformanceStatus();
            final List<HomeActivityLog.Entry> entries =
                    new ArrayList<>(HomeActivityLog.recent(context, MAX_HOME_ACTIVITY));
            final Account currentResult = account;
            final Account[] accountsResult = accounts;
            final Bitmap faceResult = face;
            Tools.runOnUiThread(() -> {
                if (released) return;
                currentAccount = currentResult;
                savedAccounts = accountsResult;
                avatar = faceResult;
                instances = loaded;
                performanceStatus = status;
                activityEntries = entries;
                loaded = true;
                render();
            });
        });
    }

    /** Which renderer the next launch uses; the same decision the Settings row makes (PerformanceStatus). */
    private PerformanceStatus readPerformanceStatus() {
        boolean vulkan = RendererApiPolicy.isVulkan(LauncherPreferences.PREF_RENDERER);
        boolean usable = false;
        boolean failed = false;
        try {
            usable = RendererCache.isMobileGluesUsable(context);
            failed = PerformanceMobileGluesGuard.lastSwapFailed(context);
        } catch (RuntimeException ignored) {
            // Only the label depends on this: without the answer the card says the plugin is missing, as Settings does.
        }
        return PerformanceStatus.resolve(vulkan, usable, failed);
    }

    private void render() {
        renderAccount();
        renderInstallations();
        renderPerformance();
        renderActivity();
        renderLastPlayed();

        boolean ready = !instances.isEmpty();
        statusText.setText(ready ? R.string.urinth_status_ready : R.string.urinth_status_none);
        statusDot.setSelected(ready);
    }

    private void renderAccount() {
        if (currentAccount == null) {
            accountName.setText(R.string.urinth_account_guest);
            accountStatus.setText(R.string.urinth_account_choose);
            accountAvatar.setImageResource(R.drawable.urinth_home_block);
        } else {
            accountName.setText(currentAccount.username);
            accountStatus.setText(currentAccount.isMicrosoft
                    ? R.string.urinth_account_microsoft : R.string.urinth_account_local);
            if (avatar != null) accountAvatar.setImageBitmap(avatar);
            else accountAvatar.setImageResource(R.drawable.urinth_home_block);
        }
    }

    private void renderLastPlayed() {
        DisplayInstance target = pickPlayTarget();
        if (target == null) {
            lastPlayedName.setText(R.string.urinth_last_played);
        } else {
            String version = latestLabel(target.versionId);
            if (version == null) version = InstallationLabels.minecraftVersion(target.versionId);
            lastPlayedName.setText(InstallationLabels.chooserText(labelFor(target), version));
        }
    }

    private void renderInstallations() {
        installationsList.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(context);
        for (int i = 0; i < instances.size(); i++) {
            DisplayInstance instance = instances.get(i);
            View row = inflater.inflate(R.layout.item_urinth_installation, installationsList, false);
            ((ImageView) row.findViewById(R.id.urinth_row_icon)).setImageDrawable(
                    InstanceIconProvider.fetchIcon(context.getResources(), instance));
            ((TextView) row.findViewById(R.id.urinth_row_name)).setText(labelFor(instance));
            ((TextView) row.findViewById(R.id.urinth_row_version)).setText(summaryFor(instance));
            // The Play button above already starts the chosen installation, so a row only opens its editor.
            row.setOnClickListener(v -> openEditor(instance));
            installationsList.addView(row);
        }
        installationsEmpty.setVisibility(instances.isEmpty() ? View.VISIBLE : View.GONE);
        installationsCount.setText(String.valueOf(instances.size()));
        installationsCount.setVisibility(instances.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /**
     * The Performance card only reports: Performance Mode is always on (see PerformanceProfile), so there is
     * nothing to switch. It shows what the next launch uses, the same facts Settings lists.
     */
    private void renderPerformance() {
        boolean on = LauncherPreferences.PREF_PERFORMANCE_MODE;
        perfState.setSelected(on);
        perfState.setText(on ? R.string.urinth_perf_state_on : R.string.urinth_perf_state_off);
        perfIcon.setAlpha(on ? 1f : 0.6f);

        int renderer = 0;
        int note = 0;
        if (!on) {
            renderer = R.string.urinth_perf_renderer_ltw;
        } else if (performanceStatus != null) {
            switch (performanceStatus) {
                case VULKAN:
                    renderer = R.string.urinth_perf_renderer_vulkan;
                    break;
                case MOBILEGLUES:
                    renderer = R.string.urinth_perf_renderer_mobileglues;
                    note = R.string.urinth_perf_renderer_mobileglues_note;
                    break;
                case PAUSED:
                    renderer = R.string.urinth_perf_renderer_ltw;
                    note = R.string.urinth_perf_renderer_paused_note;
                    break;
                case PLUGIN_MISSING:
                default:
                    renderer = R.string.urinth_perf_renderer_ltw;
                    note = R.string.urinth_perf_renderer_missing_note;
                    break;
            }
        }
        if (renderer == 0) perfRendererValue.setText("");
        else perfRendererValue.setText(renderer);
        if (note == 0) {
            perfRendererNote.setVisibility(View.GONE);
        } else {
            perfRendererNote.setText(note);
            perfRendererNote.setVisibility(View.VISIBLE);
        }

        int megabytes = LauncherPreferences.PREF_RAM_ALLOCATION;
        perfMemoryValue.setText(HomeFacts.inGigabytes(megabytes)
                ? context.getString(R.string.urinth_perf_memory_gb, HomeFacts.gigabytes(megabytes))
                : context.getString(R.string.urinth_perf_memory_mb, megabytes));
    }

    private void renderActivity() {
        activityList.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(context);
        long now = System.currentTimeMillis();
        int accent = accent();
        float density = context.getResources().getDisplayMetrics().density;
        for (HomeActivityLog.Entry entry : activityEntries) {
            View row = inflater.inflate(R.layout.item_urinth_activity, activityList, false);
            ImageView icon = row.findViewById(R.id.urinth_activity_icon);
            icon.setImageResource(activityIcon(entry.type));
            UrinthHomeTheme.chip(icon, accent, density);
            ((TextView) row.findViewById(R.id.urinth_activity_text)).setText(entry.text);
            ((TextView) row.findViewById(R.id.urinth_activity_age)).setText(ageLabel(now, entry.timeMillis));
            activityList.addView(row);
        }
        activityEmpty.setVisibility(activityEntries.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private static int activityIcon(String type) {
        if (HomeActivityLog.TYPE_PLAY.equals(type)) return R.drawable.ic_urinth_play;
        if (HomeActivityLog.TYPE_INSTALL.equals(type)) return R.drawable.ic_urinth_plus;
        if (HomeActivityLog.TYPE_UPDATE.equals(type)) return R.drawable.ic_urinth_refresh;
        return R.drawable.ic_urinth_clock;
    }

    private String ageLabel(long now, long then) {
        HomeActivityLog.Age age = HomeActivityLog.age(now, then);
        switch (age.unit) {
            case NOW: return context.getString(R.string.urinth_activity_now);
            case MINUTES: return context.getString(R.string.urinth_activity_minutes, age.count);
            case HOURS: return context.getString(R.string.urinth_activity_hours, age.count);
            case DAYS: return context.getString(R.string.urinth_activity_days, age.count);
            default: return DateFormat.getDateInstance(DateFormat.SHORT).format(new Date(then));
        }
    }

    /** The installation chosen for Play: the last one played if it still exists, otherwise the first. */
    private DisplayInstance pickPlayTarget() {
        if (instances.isEmpty()) return null;
        String remembered = HomeActivityLog.lastPlayedName(context);
        if (remembered != null) {
            // What is remembered is the installation's unique id; older builds remembered its
            // name, so a name still matches (the first one with that name).
            for (DisplayInstance instance : instances) {
                if (remembered.equals(instance.getId())) return instance;
            }
            for (DisplayInstance instance : instances) {
                if (remembered.equals(instance.name)) return instance;
            }
        }
        return instances.get(0);
    }

    private void launch(DisplayInstance instance) {
        if (instance == null) {
            toast(R.string.urinth_create_first);
            return;
        }
        Instances.setSelectedInstance(instance);
        HomeActivityLog.setLastPlayedName(context, rememberKey(instance));
        HomeActivityLog.record(context, HomeActivityLog.TYPE_PLAY,
                context.getString(R.string.urinth_played, labelFor(instance)));
        ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true);
        renderLastPlayed();
    }

    private void openEditor(DisplayInstance instance) {
        Instances.setSelectedInstance(instance);
        if (host != null) {
            host.showCenterFragment(InstanceEditorFragment.class, InstanceEditorFragment.TAG, null);
        } else {
            Tools.swapFragment(activity, InstanceEditorFragment.class, InstanceEditorFragment.TAG, null);
        }
    }

    private void openCreateInstallation() {
        setActiveNav(navInstallations);
        if (host != null) {
            host.showCenterFragment(ProfileTypeSelectFragment.class, ProfileTypeSelectFragment.TAG, null);
        } else {
            toast(R.string.urinth_screen_unavailable);
        }
    }

    private void openSettings() {
        if (host != null) {
            host.showCenterFragment(LauncherPreferenceFragment.class, LauncherActivity.SETTING_FRAGMENT_TAG, null);
        } else {
            toast(R.string.urinth_screen_unavailable);
        }
    }

    /** Kept so the host can still tell the home screen that a screen is open over it. */
    public void setCenterOpen(boolean open) {
    }

    private void openDownloads(DownloadCategory category, View nav) {
        if (host == null) {
            toast(R.string.urinth_screen_unavailable);
            return;
        }
        setActiveNav(nav);
        android.os.Bundle args = new android.os.Bundle();
        args.putString(DownloadsFragment.ARG_CATEGORY, category.key);
        host.showCenterFragment(DownloadsFragment.class, DownloadsFragment.TAG, args);
    }

    private void openBrowser(String category) {
        if (host == null) {
            toast(R.string.urinth_screen_unavailable);
            return;
        }
        android.os.Bundle args = new android.os.Bundle();
        args.putString(ModrinthBrowserFragment.ARG_CATEGORY, category);
        args.putString(ModrinthBrowserFragment.ARG_QUERY, "");
        host.showCenterFragment(ModrinthBrowserFragment.class, ModrinthBrowserFragment.TAG, args);
    }

    /** "Latest release" / "Latest snapshot" for the two moving version ids, otherwise null. */
    private String latestLabel(String versionId) {
        if (Instance.VERSION_LATEST_RELEASE.equalsIgnoreCase(versionId))
            return context.getString(R.string.profiles_latest_release);
        if (Instance.VERSION_LATEST_SNAPSHOT.equalsIgnoreCase(versionId))
            return context.getString(R.string.profiles_latest_snapshot);
        return null;
    }

    private String rememberKey(DisplayInstance instance) {
        String id = instance.getId();
        return id != null ? id : instance.name;
    }

    /** Name shown for an installation; never blank, so none is ever left out of a list. */
    private String labelFor(DisplayInstance instance) {
        String versionName = instance.versionId;
        if (Instance.VERSION_LATEST_RELEASE.equalsIgnoreCase(versionName))
            versionName = context.getString(R.string.profiles_latest_release);
        else if (Instance.VERSION_LATEST_SNAPSHOT.equalsIgnoreCase(versionName))
            versionName = context.getString(R.string.profiles_latest_snapshot);
        return InstallationLabels.displayName(instance.name, versionName,
                context.getString(R.string.urinth_installation_unnamed));
    }

    /** Second line of an installation row: loader and Minecraft version, or what is going on when there is no version yet. */
    private String summaryFor(DisplayInstance instance) {
        String latest = latestLabel(instance.versionId);
        if (latest != null) return latest;
        String summary = InstallationLabels.summary(instance.versionId);
        return summary != null ? summary : context.getString(R.string.urinth_installation_setting_up);
    }

    /** Opens the chooser on a fresh read of the installations, so new installs are always in it. */
    private void showLastPlayedMenu(View anchor) {
        PojavApplication.sExecutorService.execute(() -> {
            List<DisplayInstance> loaded = new ArrayList<>();
            try {
                loaded.addAll(Instances.loadDisplay().list);
            } catch (Exception ignored) {
                loaded.addAll(instances);
            }
            Tools.runOnUiThread(() -> {
                if (released) return;
                instances = loaded;
                renderInstallations();
                renderLastPlayed();
                openInstallationChooser();
            });
        });
    }

    private void openInstallationChooser() {
        if (instances.isEmpty()) {
            toast(R.string.urinth_create_first);
            return;
        }
        AlertDialog dialog = themedDialog(R.string.urinth_last_played_choose);
        LinearLayout rows = themedDialogBody(dialog);
        DisplayInstance current = pickPlayTarget();
        // Two installations can share a name (two Fabric installs, say); number the later ones.
        java.util.Map<String, Integer> seen = new java.util.HashMap<>();
        for (DisplayInstance instance : instances) {
            if (instance == null) continue;
            String title = labelFor(instance);
            String subtitle = summaryFor(instance);
            String duplicateKey = title + "|" + subtitle;
            Integer count = seen.get(duplicateKey);
            seen.put(duplicateKey, count == null ? 1 : count + 1);
            if (count != null) title = title + " #" + (count + 1);
            addInstallationRow(rows, instance, title, subtitle, instance == current, v -> {
                HomeActivityLog.setLastPlayedName(context, rememberKey(instance));
                renderLastPlayed();
                dialog.dismiss();
            });
        }
        dialog.show();
    }

    /** One installation in the chooser: loader icon, name, version underneath, tick when current. */
    private void addInstallationRow(LinearLayout container, DisplayInstance instance, String title,
                                    String subtitle, boolean highlighted, View.OnClickListener onClick) {
        int accentText = AccentShades.text(accent());
        LinearLayout row = dialogRowContainer(highlighted, onClick);

        ImageView icon = new ImageView(context);
        icon.setImageDrawable(InstanceIconProvider.fetchIcon(context.getResources(), instance));
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dpToPx(28), dpToPx(28));
        iconParams.rightMargin = dpToPx(12);
        row.addView(icon, iconParams);

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(context);
        name.setText(title);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setTextColor(highlighted ? accentText : color(R.color.urinth_text));
        name.setTextSize(14f);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        texts.addView(name);
        if (subtitle != null) {
            TextView version = new TextView(context);
            version.setText(subtitle);
            version.setSingleLine(true);
            version.setEllipsize(TextUtils.TruncateAt.END);
            version.setTextColor(color(R.color.urinth_text_muted));
            version.setTextSize(12f);
            texts.addView(version);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (highlighted) addCheck(row, accentText);
        container.addView(row);
    }

    /** Lets the player pick a saved account, delete one, or add one with the existing sign-in options. */
    public void showAccountPicker() {
        AlertDialog dialog = themedDialog(R.string.urinth_account_title);
        LinearLayout rows = themedDialogBody(dialog);
        for (Account account : savedAccounts) {
            boolean isCurrent = currentAccount != null && currentAccount.username.equals(account.username);
            addDialogRow(rows, account.username, isCurrent, v -> {
                Accounts.setCurrent(account);
                refresh();
                dialog.dismiss();
            }, v -> {
                dialog.dismiss();
                confirmDeleteAccount(account);
            });
        }
        addDialogRow(rows, context.getString(R.string.urinth_account_add), false, v -> {
            dialog.dismiss();
            showSignInOptions();
        }, null, R.drawable.ic_urinth_plus);
        dialog.show();
    }

    private void confirmDeleteAccount(Account account) {
        AlertDialog dialog = new AlertDialog.Builder(activity, R.style.UrinthAlertDialog)
                .setTitle(R.string.urinth_account_delete_title)
                .setMessage(context.getString(R.string.urinth_account_delete_message, account.username))
                .setPositiveButton(R.string.urinth_account_delete_confirm, (d, w) -> {
                    Accounts.delete(account);
                    refresh();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        dialog.show();
    }

    private void showSignInOptions() {
        AlertDialog dialog = themedDialog(R.string.urinth_account_add);
        LinearLayout rows = themedDialogBody(dialog);
        addDialogRow(rows, "Microsoft", false, v -> {
            dialog.dismiss();
            Tools.swapFragment(activity, MicrosoftLoginFragment.class, MicrosoftLoginFragment.TAG, null);
        }, null);
        addDialogRow(rows, "Ely.by", false, v -> {
            dialog.dismiss();
            Tools.swapFragment(activity, ElyByLoginFragment.class, ElyByLoginFragment.TAG, null);
        }, null);
        addDialogRow(rows, "Local", false, v -> {
            dialog.dismiss();
            Tools.swapFragment(activity, LocalLoginFragment.class, LocalLoginFragment.TAG, null);
        }, null);
        dialog.show();
    }

    /**
     * Builds an otherwise-empty AlertDialog with the white rounded card chrome (urinth_dialog_bg) instead of
     * the plain system dialog look, and a title in the launcher's own type style.
     */
    private AlertDialog themedDialog(int titleRes) {
        int accentText = AccentShades.text(accent());
        TextView title = new TextView(context);
        title.setText(titleRes);
        title.setTextColor(color(R.color.urinth_text));
        title.setTextSize(16f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        int pad = dpToPx(20);
        title.setPadding(pad, pad, pad, dpToPx(8));

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setCustomTitle(title)
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        dialog.getWindow().setBackgroundDrawableResource(R.drawable.urinth_dialog_bg);
        if (!UrinthMotion.reduced()) dialog.getWindow().setWindowAnimations(R.style.UrinthDialogAnim);
        dialog.getWindow().setDimAmount(0.32f);
        dialog.setOnShowListener(d -> {
            Button cancel = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
            if (cancel != null) cancel.setTextColor(accentText);
        });
        return dialog;
    }

    /** Creates the scrollable row container for a themedDialog and attaches it as the dialog's body. */
    private LinearLayout themedDialogBody(AlertDialog dialog) {
        LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        int sidePad = dpToPx(12);
        rows.setPadding(sidePad, 0, sidePad, dpToPx(6));
        ScrollView scroll = new ScrollView(context);
        scroll.addView(rows, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        dialog.setView(scroll);
        return rows;
    }

    /** The empty row of a dialog list: rounded, with a light ripple, tinted when it is the current choice. */
    private LinearLayout dialogRowContainer(boolean highlighted, View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(UrinthHomeTheme.dialogRow(context, accent(), highlighted));
        row.setMinimumHeight(dpToPx(48));
        row.setPadding(dpToPx(14), dpToPx(10), dpToPx(14), dpToPx(10));
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowParams.topMargin = dpToPx(3);
        rowParams.bottomMargin = dpToPx(3);
        row.setLayoutParams(rowParams);
        row.setOnClickListener(onClick);
        return row;
    }

    private void addCheck(LinearLayout row, int tintColor) {
        ImageView check = new ImageView(context);
        check.setImageResource(R.drawable.ic_urinth_check);
        check.setImageTintList(ColorStateList.valueOf(tintColor));
        LinearLayout.LayoutParams checkParams = new LinearLayout.LayoutParams(dpToPx(18), dpToPx(18));
        checkParams.leftMargin = dpToPx(8);
        row.addView(check, checkParams);
    }

    /** A single selectable row in a themed dialog, with an optional trailing delete (trash) icon. */
    private void addDialogRow(LinearLayout container, String text, boolean highlighted,
                               View.OnClickListener onClick, View.OnClickListener onDelete) {
        addDialogRow(container, text, highlighted, onClick, onDelete, 0);
    }

    private void addDialogRow(LinearLayout container, String text, boolean highlighted,
                               View.OnClickListener onClick, View.OnClickListener onDelete, int leadingIconRes) {
        int accent = accent();
        int accentText = AccentShades.text(accent);
        LinearLayout row = dialogRowContainer(highlighted, onClick);

        if (leadingIconRes != 0) {
            ImageView icon = new ImageView(context);
            icon.setImageResource(leadingIconRes);
            icon.setImageTintList(ColorStateList.valueOf(accentText));
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dpToPx(18), dpToPx(18));
            iconParams.rightMargin = dpToPx(12);
            icon.setLayoutParams(iconParams);
            row.addView(icon);
        }

        TextView label = new TextView(context);
        label.setText(text);
        label.setTextColor(highlighted ? accentText : color(R.color.urinth_text));
        label.setTextSize(14f);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        row.addView(label, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (highlighted) addCheck(row, accentText);

        if (onDelete != null) {
            ImageView trash = new ImageView(context);
            trash.setImageResource(R.drawable.ic_urinth_trash);
            trash.setImageTintList(ColorStateList.valueOf(color(R.color.urinth_danger)));
            trash.setBackground(UrinthHomeTheme.dialogRow(context, accent, false));
            int trashPad = dpToPx(7);
            trash.setPadding(trashPad, trashPad, trashPad, trashPad);
            LinearLayout.LayoutParams trashParams = new LinearLayout.LayoutParams(dpToPx(34), dpToPx(34));
            trashParams.leftMargin = dpToPx(10);
            trash.setLayoutParams(trashParams);
            trash.setOnClickListener(onDelete);
            row.addView(trash);
        }

        container.addView(row);
    }

    private int dpToPx(float dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    /** Gives the "Ultra" part of the UrinthUltra name the accent colour. It starts at character 6. */
    private static void colourUltra(TextView view, int accent) {
        SpannableString text = new SpannableString(view.getText().toString());
        if (text.length() > 6) {
            text.setSpan(new ForegroundColorSpan(accent), 6, text.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        view.setText(text);
    }

    /**
     * Shows the real photo drawable with this name (for example urinth_photo_hero) when the project
     * has one in res/drawable. Without that file the view stays a plain panel, so no artwork is
     * drawn in its place.
     */
    private void setPhoto(ImageView view, String name) {
        int id = context.getResources().getIdentifier(name, "drawable", context.getPackageName());
        if (id != 0) view.setImageResource(id);
        else view.setImageDrawable(null);
    }

    private void toast(int messageRes) {
        Toast.makeText(context, messageRes, Toast.LENGTH_SHORT).show();
    }
}
