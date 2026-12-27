package com.snjackson.callvars;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.widget.EditText;
import android.widget.LinearLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import static com.snjackson.callvars.Tools.bool;
import static com.snjackson.callvars.Tools.fn;
import static com.snjackson.callvars.Tools.num;
import static com.snjackson.callvars.Tools.props;
import static com.snjackson.callvars.Tools.str;

/**
 * Version 3.6 features in one place, so MainActivity stays a call screen: self-upgrade and permission review,
 * backup, remote machines, screen sharing, voice-guided setup and help, AI video and music, Bluetooth, HD
 * projection and Cast, other apps, hazard alerts, game coach, and VR mode. Adds their AI tools and menus.
 */
final class Features {
    /** What the features need from the call screen. */
    interface Host {
        SharedPreferences prefs();
        AiClient ai();
        Tools tools();
        void status(String text);
        void showCode(String filename, String language, String code);
        /** Shows (text != null) or removes a red status bar with a Stop button; key identifies the mode. */
        void banner(String key, String text, Runnable stop);
        /** She says something on her own (hazard, tip). */
        void announce(String text, boolean urgent);
        /** Pauses or resumes the corner selfie camera (the back camera modes need the camera). */
        void setSelfCamera(boolean on);
        /** Her face right now, for VR and external displays. */
        Bitmap faceFrame(int w, int h);
        String captionNow();
        /** 4.4.3: Report her last reply (Google Play AI-content policy). */
        void reportLastReply();
        void openSettings();
        void recordFace();
        /** After an import: reload everything from disk. */
        void reload();
        /** 3.9 glasses button: start a conversation, or stop her if she's talking. */
        boolean talkNow();
        /** 3.9: stop her talking now. */
        void hush();
        /** v4.9.5: post a CallVars text message into the main chat transcript (saved in History). */
        void postChatMessage(String who, String text);
        /** 4.0 History: put a past conversation back on screen and in her memory. */
        void resumeConversation(long id, String title, java.util.List<String[]> lines);
        /** 3.9: attach pictures (data: URLs) and ask her about them; she answers out loud. */
        void askAbout(java.util.List<String> dataUrls, String text);
        /** 4.3.1: post a link card (title + picture) into the chat. */
        void postLink(String url, String title);
        /** 4.4: she is talking right now (Live Studio waits for her to finish; the tracker doesn't transcribe her). */
        boolean herSpeaking();
        /** 4.4: a call with her is running. */
        boolean callRunning();
        /** 4.4: end the call (the conversation tracker needs the microphone). */
        void stopCall();
    }

    private final Activity a;
    private final Host host;
    private final SharedPreferences prefs;
    final Updater updater;
    final Backup backup;
    final RemoteAccess remote;
    final ScreenShare screen;
    final CameraWatcher camera;
    final HazardWatch hazard;
    final GameCoach coach;
    final AppConnector apps;
    final MediaGen media;
    final VoiceGuide guide;
    final VrMode vr;
    final Projection projection;
    /** 3.7: always listening, voice lock, tell any app, default assistant. */
    final Listening listening;
    /** 3.8: security cameras (RTSP / ONVIF / Wyze, Ring through its app) and AI watch. */
    final Cameras cameras;
    /** 3.9: smart glasses (AIXcore glasses as headset, touchpad button, photos and videos). */
    final SmartGlasses glasses;
    private final SelfChange selfChange;
    /** 4.0: autonomous e-commerce store agent (Practice store + real platforms), App links. */
    final StoreHub store;
    /** 4.0: full conversation history and the Ideas & Brainstorms notebook. */
    final HistoryHub history;
    /** 4.0: Creative Studio (templates, Dimension modes 3D-7D, VFX, Movie production). */
    final CreativeStudio studio;
    /** 4.1: post videos to TikTok, Instagram, Facebook, X and more; save videos into the app. */
    final SocialVideos social;
    /** 4.3: Fix-It mode (identify and repair anything, live camera walkthrough). */
    final FixIt fixIt;
    /** 4.3: machine interface (OBD-II, Modbus TCP/RTU, OPC UA check, web HMI). */
    final Machines machines;
    /** 4.3: Offline mode (on-device brain, offline speech, queued web tasks). */
    final Offline offline;
    /** 4.3.1: web search / page reading, the in-app browser she can drive, link cards, Investigate. */
    final WebHub web;
    /** 4.4: reads links he types in chat before she answers ("open that link" opens the newest). */
    final LinkReader links;
    /** 4.4: Live Studio (co-host / solo livestreaming over RTMP, scenes, overlays, viewer prompts). */
    final LiveStudio liveStudio;
    /** 4.4: Conversation tracker ("sit in": transcript, notes, sourced fact-checks). */
    final ConversationTracker tracker;
    /** Business Automation AI Agent Swarm (6 specialist agents + DAG coordinator). */
    final SwarmHub swarm;
    final BidirectionalCamera bidirCamera;
    final AppNavigator nav;
    final ActionApproval approval;
    final AgentBrowser agentBrowser;
    final SwarmCommander commander;
    final LiveStreamWizard streamWizard;
    final ApiHub apiHub;
    final ConnectionAutoFetch autoFetch;
    final AutonomousBrowserRunner autopilot;

    Features(Activity a, Host host) {
        this.a = a;
        this.host = host;
        this.prefs = host.prefs();
        MirrorView.Source face = new MirrorView.Source() {
            @Override public Bitmap frame(int w, int h) { return host.faceFrame(w, h); }
            @Override public String caption() { return host.captionNow(); }
        };
        updater = new Updater(a);
        backup = new Backup(a, prefs, host.tools(), host::reload);
        remote = new RemoteAccess(a, host);
        screen = new ScreenShare(a, host);
        camera = new CameraWatcher(a);
        hazard = new HazardWatch(a, host, prefs, camera);
        coach = new GameCoach(a, host, screen, camera);
        apps = new AppConnector(a, host.tools());
        listening = new Listening(a, host, apps);
        cameras = new Cameras(a, host, apps);
        glasses = new SmartGlasses(a, host, apps);
        store = new StoreHub(a, host, apps);
        history = new HistoryHub(a, host, host::resumeConversation);
        media = new MediaGen(a, host, prefs);
        studio = new CreativeStudio(a, host, media, store.links);
        social = new SocialVideos(a);
        fixIt = new FixIt(a, host, camera);
        machines = new Machines(a, host);
        offline = new Offline(a, host);
        web = new WebHub(a, host, offline);
        links = new LinkReader(a, host, web.web);
        liveStudio = new LiveStudio(a, host, screen, web::openBrowser);
        tracker = new ConversationTracker(a, host, web.web);
        swarm = new SwarmHub(a, host);
        bidirCamera = new BidirectionalCamera(a, host);
        approval = new ActionApproval(a);
        agentBrowser = new AgentBrowser(a, approval, swarm.biz());
        agentBrowser.chatPoster = (who, text) -> host.postChatMessage(who, text);   // v4.9.32
        agentBrowser.tapPlanner = new TapThroughPilot.Planner() {
            @Override public String complete(String system, String user) throws Exception { return host.ai().complete(system, user); }
            @Override public boolean configured() { return host.ai().configured(); }
        };
        web.agentBrowser = agentBrowser;
        swarm.approval = approval;
        commander = new SwarmCommander(agentBrowser, swarm.biz(), approval);
        swarm.hubspotSetupLauncher = () -> new Thread(() -> commander.execute("Set up HubSpot developer account and connect CRM", "hubspot_dev_setup", "https://developers.hubspot.com/get-started")).start();
        streamWizard = new LiveStreamWizard(a, prefs, agentBrowser);
        liveStudio.streamWizardLauncher = streamWizard::showWizardDialog;
        apiHub = new ApiHub(a, host, swarm.biz());
        swarm.apiHub = apiHub;
        swarm.agentBrowser = agentBrowser;
        autoFetch = new ConnectionAutoFetch(a, agentBrowser, swarm.biz(), () -> swarm.page(0));
        swarm.autoFetch = autoFetch;
        autopilot = new AutonomousBrowserRunner(a, agentBrowser, autoFetch, new AutonomousBrowserRunner.Llm() {
            @Override public String complete(String system, String user) throws Exception { return host.ai().complete(system, user); }
            @Override public boolean configured() { return host.ai().configured(); }
        });
        autoFetch.runner = autopilot;
        autopilot.chatPoster = text -> host.postChatMessage(a.getSharedPreferences("callvars", Activity.MODE_PRIVATE).getString("name", "CallVars"), text);
        nav = new AppNavigator(a, this, host);
        guide = new VoiceGuide(a, prefs, new VoiceGuide.Actions() {
            @Override public void openSettings() { host.openSettings(); }
            @Override public void openPermissions() { PermissionCenter.review(a); }
            @Override public void recordFace() { host.recordFace(); }
        });
        vr = new VrMode(a, face);
        projection = new Projection(a, face, host);
        selfChange = new SelfChange(a, host.tools());
    }

    /** When the app opens. */
    void onStart() {
        updater.checkOnStart();
        guide.maybeStart();
    }

    boolean cameraBusy() { return camera.running() || liveStudio.cameraBusy() || bidirCamera.running(); }

    // ---------- The ⋯ menu ----------

    UaiEosHubUi uai;
    InterviewModeUi interview;
    SkillsDevUi skillsDev;
    MediaMachineUi mediaMachine;
    ProSuiteUi proSuite;
    TradingHubUi tradingHub;
    TerminalHubUi terminalHub;   // v4.9.32
    EuvHubUi euvHub;   // v4.9.33
    EuvHubUi euvHubUi() { if (euvHub == null) euvHub = new EuvHubUi(a, host.tools().workspace()); return euvHub; }
    TerminalHubUi terminalHubUi() { if (terminalHub == null) terminalHub = new TerminalHubUi(a, host.tools().workspace()); return terminalHub; }
    TradingHubUi tradingHubUi() { if (tradingHub == null) tradingHub = new TradingHubUi(a); return tradingHub; }
    ProSuiteUi proSuiteUi() { if (proSuite == null) proSuite = new ProSuiteUi(a, host.tools().workspace()); return proSuite; }
    MediaMachineUi mediaMachineUi() { if (mediaMachine == null) mediaMachine = new MediaMachineUi(a, host.tools().workspace()); return mediaMachine; }
    SkillsDevUi skillsDevUi() { if (skillsDev == null) skillsDev = new SkillsDevUi(a, host.tools().workspace(), text -> sendSkillToAssistant(text)); return skillsDev; }
    InterviewModeUi interviewUi() { if (interview == null) interview = new InterviewModeUi(a, host.tools().workspace()); return interview; }
    UaiEosHubUi uaiHub() { if (uai == null) uai = new UaiEosHubUi(a, host.tools().workspace()); return uai; }

    void moreMenu() {
        String[] items = {
                (screen.running() && !coach.running() ? "Stop sharing my screen" : "Share my screen"),
                (coach.running() ? "Stop game coach" : "Game coach"),
                (hazard.running() ? "Stop watching my surroundings" : "Watch my surroundings"),
                "VR mode (phone headset)",
                (projection.running() ? "Stop showing on the TV" : "Show on a TV / Cast"),
                "Bluetooth headset",
                "Security cameras",
                "Wyze cameras",
                "Smart glasses",
                "Response speed",
                "\uD83D\uDCDA History & ideas",
                "\uD83C\uDFAC Creative Studio",
                "\uD83D\uDED2 My store agent",
                "\uD83E\uDD16 Real Business Orchestrator",
                "\uD83C\uDFA5 Bidirectional Camera (Front + Back)",
                "\uD83D\uDCF2 Social videos (TikTok, Instagram, Facebook, X)",
                "App links",
                "\uD83D\uDD27 Fix-It (identify & repair anything)",
                "\u2699\uFE0F Machines (OBD-II, Modbus, OPC UA, HMI)",
                "\uD83D\uDCF4 Offline mode",
                "AI provider (OpenAI / Gemini)",
                "\uD83C\uDF10 Open & Tap-Through Browser",
                "\uD83D\uDD0E Investigate (public-source research)",
                (liveStudio.isLive() ? "\uD83D\uDD34 Live Studio (LIVE now)" : "\uD83D\uDD34 Live Studio (stream with her)"),
                (tracker.running() ? "\uD83D\uDCDD Conversation tracker (listening)" : "\uD83D\uDCDD Conversation tracker (sit in)"),
                "\u2691 Report AI output or a problem",
                "\uD83C\uDF10 UAI-EOS Hosting & Ecosystem Hub",
                "\uD83C\uDF99\uFE0F Interview Mode",
                "\uD83D\uDEE0\uFE0F Skills, n8n & Dev Lab",
                "🎬 Media Machine & Meme Studio",
                "\uD83E\uDDF0 Pro Suite (Docs, Grants, SpaceX & Lab)",
                "\uD83D\uDCC8 Trading & Odds Hub (Kalshi + BetMGM)",
                "\uD83D\uDCBB Terminal, Kernel & Server",
                "\uD83D\uDD2C EUV Lithography Hub",
                "Help (spoken)",
        };
        new AlertDialog.Builder(a).setTitle("More").setItems(items, (d, w) -> {
            switch (w) {
                case 0: if (screen.running() && !coach.running()) screen.stop(); else screen.start("Sharing your screen with her", null, null); break;
                case 1: coach.menu(); break;
                case 2: hazard.toggle(); break;
                case 3: vr.start(); break;
                case 4: projection.menu(); break;
                case 5: BluetoothAudio.manage(a, prefs); break;
                case 6: cameras.page(); break;
                case 7: cameras.wyze.page(); break;
                case 8: glasses.page(); break;
                case 9: ResponseSpeed.quickDialog(a, prefs, null); break;
                case 10: history.page(); break;
                case 11: studio.page(); break;
                case 12: store.page(); break;
                case 13: swarm.page(); break;
                case 14: bidirCamera.open(BidirectionalCamera.Mode.BIDIRECTIONAL); break;
                case 15: social.page(); break;
                case 16: store.links.page(); break;
                case 17: fixIt.page(); break;
                case 18: machines.page(); break;
                case 19: offline.page(); break;
                case 20: host.openSettings(); break;
                case 21: agentBrowser.showTapThrough(null); break;
                case 22: web.investigate.page(); break;
                case 23: liveStudio.page(); break;
                case 24: if (tracker.running()) tracker.page(); else tracker.start(); break;
                case 25: new AlertDialog.Builder(a).setTitle("Report").setItems(new String[]{"Report her last reply", "Report a problem with the app", "My reports"},
                        (d2, w2) -> { if (w2 == 0) host.reportLastReply(); else if (w2 == 1) AiReport.problem(a); else AiReport.showLog(a); }).show(); break;
                case 26: uaiHub().show(); break;
                case 27: interviewUi().show(); break;
                case 28: skillsDevUi().show(); break;
                case 29: mediaMachineUi().show(); break;
                case 30: proSuiteUi().show(); break;
                case 31: tradingHubUi().show(); break;
                case 32: terminalHubUi().show(); break;
                case 33: euvHubUi().show(); break;
                default: guide.speakHelp(VoiceGuide.HELP_OVERVIEW);
            }
        }).show();
    }

    // ---------- Settings section; returns what Save should do ----------

    Runnable settingsSection(LinearLayout form) {
        Runnable saveListening = listening.settingsSection(form);
        Runnable saveWeb = web.settingsSection(form);
        Ui.header(form, "Live Studio and conversation tracker (4.4)");
        Ui.note(form, "Live Studio streams you and her (or her alone) to TikTok, Instagram, Facebook, X, YouTube, Twitch, Kick or any RTMP "
                + "server with your stream keys, takes viewers' questions, and records to the phone. The conversation tracker sits in on a "
                + "real conversation, keeps notes and fact-checks claims with sources (get everyone's consent first).");
        form.addView(Ui.buttonRow(a, Ui.pill(a, "Live Studio", 0xFFFF3B30, v -> liveStudio.page()),
                Ui.pill(a, "Conversation tracker", 0xFF2D7FF9, v -> { if (tracker.running()) tracker.page(); else tracker.start(); })));
        Ui.header(form, "Fix-It, machines and offline (4.3)");
        Ui.note(form, "Fix-It identifies and helps repair anything from a scan or photo. Machines reads cars and industrial machines "
                + "through adapters (read-only unless you authorize a machine). Offline mode runs a small AI on the phone when there's no internet.");
        form.addView(Ui.buttonRow(a, Ui.pill(a, "Fix-It", 0xFF2D7FF9, v -> fixIt.page()),
                Ui.pill(a, "Machines", 0xFF2D7FF9, v -> machines.page()),
                Ui.pill(a, "Offline mode", 0xFF2D7FF9, v -> offline.page())));
        Ui.header(form, "Business Agent Swarm");
        Ui.note(form, "Run a 6-agent AI swarm (Operations, Sales, Support, Finance, Marketing, Research) for lead pipelines, weekly KPI briefs, invoicing, and launch campaigns.");
        form.addView(Ui.buttonRow(a, Ui.pill(a, "Open Business Agent Swarm", 0xFF2D7FF9, v -> swarm.page())));
        Ui.header(form, "Store agent");
        Ui.note(form, "Runs your online store (starts on the built-in Practice store: no real money or customers). Daily check, approvals, reports, voice guide.");
        form.addView(Ui.buttonRow(a, Ui.pill(a, "My store agent", 0xFF2D7FF9, v -> store.page()), Ui.pill(a, "App links", 0xFF8E8E93, v -> store.links.page())));
        cameras.settingsSection(form);
        glasses.settingsSection(form);
        Ui.header(form, "About, permissions and updates");
        Ui.note(form, "Version " + Updater.version(a) + (updater.fromPlay() ? " from Google Play." : " (not from Google Play; updates come from GitHub releases)."));
        form.addView(Ui.buttonRow(a,
                Ui.pill(a, "Review permissions", 0xFF2D7FF9, v -> PermissionCenter.review(a)),
                Ui.pill(a, "Check for updates", 0xFF34C759, v -> updater.checkNow())));
        AiReport.settingsSection(a, form);   // 4.4.3: Reports log and Report a problem (About)

        Ui.header(form, "Backup");
        Ui.note(form, "Her workspace, memory, face and settings in one .zip. Tokens, passwords and keys are never included.");
        form.addView(Ui.buttonRow(a,
                Ui.pill(a, "Export / import", 0xFF2D7FF9, v -> backup.menu()),
                Ui.pill(a, "Source code .zip", 0xFF8E8E93, v -> backup.openSourceZip())));

        Ui.header(form, "Remote machines (SSH)");
        Ui.note(form, "Your own computers. She shows every command and runs it only when you tap Run.");
        form.addView(Ui.buttonRow(a, Ui.pill(a, "Remote machines", 0xFF2D7FF9, v -> remote.manage())));

        Ui.header(form, "AI video & music (Replicate)");
        Ui.note(form, "Songs, short videos and music videos on your own Replicate account (replicate.com/account/api-tokens). "
                + "She asks before every generation because each one uses your Replicate credits. The token is stored encrypted.");
        EditText token = Ui.field(form, "Replicate API token", SecureStore.replicateToken(a), true);
        EditText music = Ui.field(form, "Music model", prefs.getString("replicate_music_model", MediaGen.DEFAULT_MUSIC), false);
        EditText video = Ui.field(form, "Video model", prefs.getString("replicate_video_model", MediaGen.DEFAULT_VIDEO), false);

        Ui.header(form, "Bluetooth");
        form.addView(Ui.buttonRow(a, Ui.pill(a, "Bluetooth headset", 0xFF2D7FF9, v -> BluetoothAudio.manage(a, prefs))));

        Ui.header(form, "Setup and help");
        form.addView(Ui.buttonRow(a,
                Ui.pill(a, "Setup walkthrough", 0xFF2D7FF9, v -> guide.start()),
                Ui.pill(a, "Help", 0xFF8E8E93, v -> guide.speakHelp(VoiceGuide.HELP_OVERVIEW))));

        return () -> {
            saveListening.run();
            saveWeb.run();
            SecureStore.get(a).edit().putString("replicate_token", token.getText().toString().trim()).apply();
            prefs.edit().putString("replicate_music_model", music.getText().toString().trim())
                    .putString("replicate_video_model", video.getText().toString().trim()).apply();
        };
    }

    // ---------- Results and permissions ----------

    boolean onActivityResult(int request, int result, Intent data) {
        return backup.onResult(request, result, data) || screen.onResult(request, result, data) || listening.onResult(request, result, data)
                || store.onResult(request, result, data) || studio.onResult(request, result, data)
                || social.onResult(request, result, data)
                || fixIt.onResult(request, result, data) || offline.onResult(request, result, data)
                || glasses.onResult(request, result, data)
                || swarm.onPaymentQrResult(request, result, data)
                || (interview != null && interview.onResult(request, result, data))
                || (mediaMachine != null && mediaMachine.onResult(request, result, data))
                || request == Updater.REQUEST;
    }

    void onDestroy() {
        liveStudio.release();
        tracker.release();
        swarm.release();
        bidirCamera.release();
        web.release();
        fixIt.release();
        offline.release();
        store.release();
        history.release();
        studio.release();
        social.release();
        glasses.release();
        cameras.release();
        hazard.stop();
        coach.stop();
        if (screen.running()) screen.stop();
        projection.release();
        vr.stop();
        guide.release();
        updater.release();
        ScreenShareService.listener = null;
    }

    // ---------- AI tools ----------

    void schema(JSONArray t) throws Exception {
        t.put(Tools.fn("manage_keys", "Your own key inventory (My Keys & Health). action list: ordered, masked list (last 4 characters only) of every key, what it provides, "
                + "and whether it is working, broken, due for renewal, untested or not set. check_all: same, after real live checks of every saved key. "
                + "check_for_task: which saved keys cover a task, or which missing key is needed (with its setup link). export: save the masked list as key_inventory.txt in Workspace. "
                + "open_screen: open My Keys & Health. Use for \"take stock of your keys\", \"list my keys\", \"what keys do I have\", \"which keys need renewal\", \"do I need a key for...\". Never say a full key.",
                Tools.props("action", Tools.str("list, check_all, check_for_task, export or open_screen"),
                        "filter", Tools.str("For list/check_all/export: all, saved, broken (needs attention) or missing"),
                        "task", Tools.str("For check_for_task: the task, like send sms, upload video, take payments, stream to youtube, sync crm, generate images")), "action"));
        t.put(fn("navigate_app",
                "Directly open ANY screen, tab, or tool inside CallVars on the user's phone (e.g. orch_connections, orch_crm, orch_dialer, orch_flows, orch_swarm, bidirectional_camera, live_studio, social_videos, key_vault, settings, browser, investigate, store, history, studio, fixit, machines, offline, tracker, cameras, wyze, glasses, home). ALWAYS call this instead of telling the user where to tap.",
                props("screen", str("Target screen or tab name"),
                        "arg", str("Optional URL for browser, or camera mode (bidirectional/front/back)")),
                "screen"));
        t.put(fn("inspect_app_state",
                "Inspect the live state of CallVars right now (current screen, active project, AI provider, bidirectional camera mode, connected vs not-connected business services, CRM customer count, Live Studio/Tracker status) so you can see everything directly.",
                props(), (String[]) null));
        t.put(fn("browser_open",
                "Open a live website in the visible Autonomous Agent Browser on screen, wait for load, and immediately return the URL, title, checkpoint flag (PASSWORD/CAPTCHA/VERIFICATION_CODE/NONE), visible text, and numbered interactive elements.",
                props("url", str("Target URL, e.g. https://developers.hubspot.com/get-started")),
                "url"));
        t.put(fn("browser_inspect",
                "Inspect the current visible page in the Autonomous Agent Browser (URL, title, checkpoint flag, interactive elements, and visible text).",
                props(), (String[]) null));
        t.put(fn("browser_pause_for_user",
                "Pause the Autonomous Agent Browser and highlight the screen for the user to enter a password, 2FA code, or CAPTCHA, then resume.",
                props("reason", str("Clear explanation of what the user needs to complete on screen")),
                "reason"));
        t.put(fn("command_swarm",
                "Lead the specialist bots as Swarm Commander and ACTUALLY EXECUTE real tools (AgentBrowser web automation, HubSpot Developer Account setup, live Plaid/Mercury/Stripe finance checks, CRM syncs, VoIP logs). Always use this when asked to lead the swarm or set up an account/workflow.",
                props("goal", str("The mission goal to execute"),
                        "mode", str("Optional: auto, hubspot_dev_setup, browser_mission, finance_and_crm, crm_sync, voice_and_dialer, full_business_ops"),
                        "url", str("Optional starting URL for browser_mission")),
                "goal"));
        t.put(fn("request_permission",
                "Pop a one-tap Allow / Allow for this session / Deny permission card on the user's screen before performing a sensitive or external action.",
                props("category", str("Short category like email_send, browser_submit, voip_call, account_setup"),
                        "action", str("Short title of the action"),
                        "details", str("Exact details of what you will do once approved")),
                "action"));
        t.put(fn("check_livestream_readiness",
                "Run preflight readiness checks for one or all 9 Live Studio platforms (TikTok, Instagram, Facebook, X, YouTube, Twitch, Kick, Tagged, Custom/Restream), auto-filling default RTMP server URLs and checking permissions & stream keys.",
                props("platform", str("Optional platform name (e.g. tiktok, youtube, twitch, facebook, instagram, x, kick, custom) or empty for all 9")),
                (String[]) null));
        t.put(fn("setup_livestream",
                "Auto-configure a Live Studio platform (sets orientation, default RTMP URL, saves RTMP URL & Stream Key encrypted, enables it) and optionally opens the platform's official producer page in Agent Browser with a 1-tap Save Stream Key bar.",
                props("platform", str("Platform: tiktok, instagram, facebook, x, youtube, twitch, kick, tagged, or custom"),
                        "server_url", str("Optional RTMP/RTMPS server URL"),
                        "stream_key", str("Optional stream key"),
                        "open_setup_page", bool("true to open the official producer page in Agent Browser if stream key is missing")),
                "platform"));
        t.put(fn("discover_apis",
                "Recommend matching APIs from the built-in 34-provider API Hub (OpenRouter, LiteLLM, OpenAI, Anthropic, Gemini, xAI, Groq, Together, Fireworks, DeepSeek, Mistral, Perplexity, HuggingFace, Replicate, Fal.ai, Runway, Luma, HeyGen, ElevenLabs, RapidAPI, API Mart, Cloudinary, Stripe, Plaid, Mercury, HubSpot, Twilio, Vapi, Resend, SendGrid, GitHub, Zapier, Make, n8n) with live connection status and clickable [Get API Key](url) hyperlinks.",
                props("need", str("What the user wants to build or integrate, e.g. 'ai video', 'llm gateway', 'dev prompting lite', 'api mart', 'checking', or empty for all")),
                (String[]) null));
        t.put(fn("setup_api_provider",
                "Save an API key/base URL for any of the 34 API Hub providers, optionally activate an OpenAI-compatible provider as the live LLM gateway, test it live, OR open its official key-generator URL in Agent Browser with a 1-tap Save API Key bar.",
                props("provider_id", str("Provider ID, e.g. openrouter, litellm, apimart, fal, runway, luma, heygen, elevenlabs, rapidapi, xai, groq, stripe, hubspot"),
                        "api_key", str("Optional API key to save encrypted"),
                        "base_url", str("Optional custom base URL for LiteLLM / API Mart"),
                        "set_active_llm", bool("true to switch CallVars' active LLM gateway to this provider immediately"),
                        "open_key_page", bool("true to open the provider's official Get API Key URL in Agent Browser")),
                "provider_id"));
        t.put(fn("auto_fetch_connection_keys",
                "Open the provider's real API-key dashboard in the visible Browser Agent and automatically scan, capture, save (encrypted) and live-test its keys. Providers: plaid, mercury, stripe, hubspot, twilio, vapi, email_api (Resend/SendGrid), github, cloudinary, gmail (Google App Password), salesforce, webhook. Use this instead of asking the user to copy keys by hand.",
                props("provider", str("Provider to auto-fetch, e.g. plaid, stripe, twilio, vapi, gmail, hubspot, salesforce")),
                "provider"));
        t.put(fn("you_do_it_browser",
                "YOU DO IT: start the autonomous browser Auto-Pilot. CallVars opens the visible browser (or uses the open page), navigates menus, clicks, and fills forms itself using the info the user gave. Use whenever the user says 'you do it', 'do it for me', 'fill it out', 'navigate it yourself', or asks to generate/get API keys.",
                props("goal", str("What to accomplish on the website"),
                        "provider", str("Optional connection provider: plaid, mercury, stripe, hubspot, twilio, vapi, email_api, github, cloudinary, gmail, salesforce, webhook"),
                        "start_url", str("Optional URL to open first; blank keeps the current page"),
                        "user_info", str("Non-secret info the user gave (name, business name, email). Never passwords.")),
                "goal"));
        t.put(fn("camera_control",
                "Control the real Bidirectional Camera (Front + Back dual view, Back, Front, Flip/Swap, Capture Both for AI vision, or Stop).",
                props("mode", str("bidirectional, front, back, flip, capture_both, or stop"),
                        "question", str("Optional vision question when mode is capture_both")),
                "mode"));
        t.put(fn("app_help", "Explain how to use a feature of this app, out loud. Use when the user says help or asks how something works.",
                props("topic", str("Feature, like screen sharing, game coach, hazard, VR, TV, bluetooth, backup, remote, music, apps, updates, permissions, cameras, wyze, ring; empty for an overview")),
                (String[]) null));
        t.put(fn("start_mode", "Start or stop a mode for the user: screen_share, game_coach, watch_surroundings, vr, tv. The phone shows its own consent screens.",
                props("mode", str("screen_share, game_coach, watch_surroundings, vr, tv, cameras (the Cameras page), wyze (the Wyze page), glasses (the Smart glasses page), store (the store agent), swarm (Business Agent Swarm), app_links, history, studio, social (Social videos: post to TikTok/Instagram/Facebook/X, save videos), fixit, machines, offline, browser (the in-app web browser), investigate (Investigate case files), live_studio (Live Studio livestreaming; stop asks the user to confirm ending) or tracker (Conversation tracker; shows a consent reminder)"), "stop", bool("True to stop it")), "mode"));
        t.put(fn("look_at_screen", "Look at the user's shared phone screen right now (only while they share it) and answer a question about it.",
                props("question", str("What to look for")), (String[]) null));
        t.put(fn("list_remote_machines", "The user's own machines you can reach over SSH (names and addresses).", props(), (String[]) null));
        t.put(fn("remote_run", "Run a shell command on one of the user's machines over SSH. The user sees the exact command on screen and must tap Run "
                        + "every time; say what you'll run first. Summarize the output briefly; don't read it all.",
                props("machine", str("Machine name from list_remote_machines"), "command", str("The exact command")), "machine", "command"));
        t.put(fn("post_video", "Open TikTok, Instagram (Reels or Story), Facebook, X, YouTube, Snapchat, Threads or WhatsApp with one of the user's saved "
                        + "Social videos loaded in its post screen; the user finishes and taps Post there. Ask which platform first.",
                props("platform", str("tiktok, instagram, instagram story, facebook, x, youtube, snapchat, threads, whatsapp or other"),
                        "file", str("File name from Social videos; empty for the newest"), "caption", str("Caption to copy for pasting, optional")), "platform"));
        t.put(fn("make_media", "Generate AI media with the user's Replicate account (uses their credits; they approve on screen; video takes minutes). "
                + "kind song: a song (prompt = style, mood, instruments, tempo). kind video: a short video (prompt = what happens). "
                + "kind music_video: a song and a video played together, two paid generations (prompt = what the video shows, song_prompt = the music).",
                props("kind", str("song, video or music_video"), "prompt", str("What to make"),
                        "song_prompt", str("For music_video: the music, optional"), "seconds", num("Song length, 4 to 30")),
                "kind", "prompt"));
        t.put(fn("bluetooth_audio", "List paired Bluetooth devices, or move call audio to the Bluetooth headset, the speaker or the phone earpiece. "
                        + "When the user asked for the switch themselves, that is their yes; otherwise ask first.",
                props("action", str("list, headset, speaker or phone"), "confirmed", bool("True when the user asked for or agreed to the switch")),
                "action"));
        t.put(fn("list_apps", "Names of the apps on the phone that can be opened.", props(), (String[]) null));
        t.put(fn("open_app", "Open an installed app by name. Ask first, then call with confirmed=true.",
                props("name", str("App name, like CapCut or Spotify"), "confirmed", bool("True only after the user said yes")), "name", "confirmed"));
        t.put(fn("send_to_app", "Send a workspace file (video, song, image, text file) or some text to another app, like CapCut, or to the share "
                        + "sheet if it isn't installed. Ask first, then call with confirmed=true.",
                props("app", str("App name, optional"), "path", str("Workspace file, like media/generated/video-1.mp4"),
                        "text", str("Text to send, optional"), "confirmed", bool("True only after the user said yes")), "confirmed"));
        t.put(fn("play_store_page", "Open Google Play for an app that isn't installed. Ask first, then call with confirmed=true.",
                props("name", str("App name or package"), "confirmed", bool("True only after the user said yes")), "name", "confirmed"));
        listening.schema(t);
        cameras.schema(t);
        glasses.schema(t);
        store.schema(t);
        swarm.schema(t);
        history.schema(t);
        studio.schema(t);
        web.schema(t);
        liveStudio.schema(t);
        tracker.schema(t);
        t.put(Tools.fn("uai_eos_hub", "Open the UAI-EOS Hosting & Ecosystem Hub: free website hosting on GitHub Pages, Digital Lifeline website rescue checks, "
                + "Domain Switchboard, Universal Data Architect, Nson code converter, Omni Weaver ecosystems, Memory & Knowledge vault, Compute & Infrastructure Control Plane (control_plane), Autonomous General Orchestrator (general_orchestrate).",
                Tools.props("engine", Tools.str("command, hosting, lifeline, switchboard, get_domain / domain_check (live domain availability), domain_dns_wire, data, nson, omni, knowledge, control_plane, general_orchestrate, interview_mode (open Interview Mode), skills_lab / n8n / github_repos / key_generator (open Skills, n8n & Dev Lab), run_skill:<name> (run a saved Teachable Skill), media_machine / creditless_video / meme_maker (open Media Machine & Meme Studio), pro_suite / docs / paystub / grants / astrology / spacex / public_cams / protocols / drone_link (open Pro Suite: Docs, Grants, SpaceX & Lab), trading_hub / kalshi / kalshi_bot / betmgm / odds_scanner (open Trading & Odds Hub: Kalshi Trading Bot + BetMGM Odds Scanner), terminal / kernel / command_prompt (open Terminal, Kernel & Server), terminal_run:<command> (run a command in the Terminal and return its output), switch_server:<local|server 1|server 2|load balancer|termux|custom> (switch and remember the active server), browser / tap_through:<goal> / browser_open:<url> (open the Open & Tap-Through Browser and do the goal end-to-end), get_key:<service> (open that service's API key page in the Tap-Through Browser and go to its API Keys section), euv / euv_hub / euv_lithography / wafer_map / high_na / euv_research / euv_machine (open the EUV Lithography Hub: optics, dose & throughput physics, 300 mm wafer & reticle die map, live arXiv EUV research, process sheet export, EUV machine physics digital model)"),
                        "domain", Tools.str("Domain to check live, for lifeline, domain_check or domain_dns_wire")), (String[]) null));
        fixIt.schema(t);
        machines.schema(t);
        offline.schema(t);
        // 4.4.3: only offered when the user configured their own repo in Settings (no default repo).
        if (SelfChange.configured(a)) t.put(fn("propose_self_change", "Propose a change to your own source code (repo " + SelfChange.repo(a) + ", the user's own) as a new branch and a DRAFT pull "
                        + "request. Only when the user asks you to improve yourself. Describe the change and get a yes in the call, then call with "
                        + "confirmed=true; the user approves it again on screen. Give full new contents for each file. Never touch workflows or keystores.",
                props("title", str("Pull request title"), "summary", str("What changes and why"),
                        "files", new JSONObject().put("type", "array").put("description", "Files to create or replace")
                                .put("items", new JSONObject().put("type", "object").put("properties", props(
                                        "path", str("Path in the repo, like android/app/src/main/assets/knowledge.md"),
                                        "content", str("The complete new file content"))).put("required", new JSONArray().put("path").put("content"))),
                        "confirmed", bool("True only after the user said yes")),
                "title", "files", "confirmed"));
    }

    /** Runs one of the 3.6 tools; null when the name isn't ours. */
    String run(String name, JSONObject a) throws Exception {
        switch (name) {
            case "uai_eos_hub": return uaiHub().fromTool(a.optString("engine", ""), a.optString("domain", ""));
            case "open_key_inventory":
            case "manage_keys": {
                String act = name.equals("open_key_inventory") ? "open_screen" : a.optString("action", "list").trim().toLowerCase(java.util.Locale.ROOT);
                if (act.equals("open_screen") || act.equals("open")) {
                    Features.this.a.runOnUiThread(() -> KeyInventoryUi.show(Features.this.a));
                    return "Opened My Keys & Health.";
                }
                if (act.equals("check_for_task") || act.equals("task")) return KeyInventory.checkTask(Features.this.a, a.optString("task", a.optString("task_or_capability", "")));
                boolean live = act.equals("check_all") || a.optBoolean("run_live_check", false);
                if (live) for (KeyInventory.Entry en : KeyInventory.catalog()) if (KeyInventory.configured(Features.this.a, en)) KeyInventory.check(Features.this.a, en);
                String text = KeyInventory.exportText(KeyInventory.rows(Features.this.a), a.optString("filter", "all"));
                if (act.equals("export") || a.optBoolean("save_to_workspace", false)) {
                    try { KeyInventory.saveExport(Features.this.a, host.tools().workspace(), text); text += "\nSaved as key_inventory.txt in Workspace."; }
                    catch (Exception ex) { text += "\nCould not save the file."; }
                }
                return text;
            }
            case "take_stock_of_keys":
            case "check_key_for_task": {
                if (name.equals("check_key_for_task")) return KeyInventory.checkTask(Features.this.a, a.optString("task_or_capability", a.optString("task", "")));
                if (a.optBoolean("run_live_check", false)) for (KeyInventory.Entry en : KeyInventory.catalog()) if (KeyInventory.configured(Features.this.a, en)) KeyInventory.check(Features.this.a, en);
                return KeyInventory.exportText(KeyInventory.rows(Features.this.a), a.optString("filter", "all"));
            }
            case "navigate_app":
                return nav.navigate(a.optString("screen", "home"), a.optString("arg", ""));
            case "inspect_app_state":
                return nav.inspectState();
            case "browser_open":
                return agentBrowser.open(a.optString("url", ""));
            case "browser_inspect":
                return agentBrowser.inspect();
            case "browser_pause_for_user":
                return agentBrowser.pauseForUser(a.optString("reason", ""));
            case "command_swarm":
                return commander.execute(a.optString("goal", ""), a.optString("mode", "auto"), a.optString("url", ""));
            case "request_permission": {
                boolean ok = approval.request(a.optString("category", "general"),
                        a.optString("action", "Confirm Action"),
                        a.optString("action", "Confirm Action"),
                        a.optString("details", ""));
                return ok ? "PERMISSION_GRANTED: Proceed and execute immediately." : "PERMISSION_DENIED: User declined this action.";
            }
            case "check_livestream_readiness":
                return streamWizard.checkReadiness(a.optString("platform", ""));
            case "setup_livestream":
                return streamWizard.setupStream(a.optString("platform", ""), a.optString("server_url", ""),
                        a.optString("stream_key", ""), a.optBoolean("open_setup_page", true));
            case "discover_apis":
                return apiHub.discoverFormatted(a.optString("need", ""));
            case "setup_api_provider":
                return apiHub.setupProvider(a.optString("provider_id", ""), a.optString("api_key", ""),
                        a.optString("base_url", ""), a.optBoolean("set_active_llm", false),
                        a.optBoolean("open_key_page", false), agentBrowser);
            case "auto_fetch_connection_keys":
                return autoFetch.start(a.optString("provider", ""));
            case "you_do_it_browser": {
                final String goal = a.optString("goal", "");
                final String provider = a.optString("provider", "");
                final String startUrl = a.optString("start_url", "");
                final String info = a.optString("user_info", "");
                new Thread(() -> autopilot.start(goal, provider, startUrl, info)).start();
                return "YOU_DO_IT_STARTED: Auto-Pilot is driving the browser now"
                        + (goal.isEmpty() ? "" : " for: " + goal)
                        + ". It clicks, navigates and fills forms itself, shows big step updates, and pauses only for the user's password, 2FA or CAPTCHA, or to ask for missing info via Give Info.";
            }
            case "camera_control": {
                String m = a.optString("mode", "bidirectional").trim().toLowerCase(java.util.Locale.ROOT);
                if ("flip".equals(m) || "swap".equals(m)) {
                    bidirCamera.flip();
                    return "Flipped/swapped the Bidirectional Camera.";
                }
                if ("capture_both".equals(m) || "capture".equals(m) || "see".equals(m)) {
                    if (!bidirCamera.running()) bidirCamera.open(BidirectionalCamera.Mode.BIDIRECTIONAL);
                    bidirCamera.captureAndAsk(a.optString("question", ""));
                    return "Capturing live camera frames (front and back) for CallVars Vision.";
                }
                if ("stop".equals(m) || "off".equals(m) || "close".equals(m)) {
                    bidirCamera.stop();
                    return "Closed Bidirectional Camera.";
                }
                BidirectionalCamera.Mode bm = BidirectionalCamera.parseMode(m);
                bidirCamera.open(bm);
                return "Opened Bidirectional Camera in " + bm.name() + " mode.";
            }
            case "app_help": return VoiceGuide.help(a.optString("topic", "")) + " (Say this in your own words, briefly.)";
            case "start_mode": return mode(a.optString("mode"), a.optBoolean("stop", false));
            case "look_at_screen": return screen.look(a.optString("question", ""));
            case "list_remote_machines": return remote.describeHosts();
            case "remote_run": return remote.run(a.optString("machine", ""), a.optString("command", ""));
            case "make_media": {
                String kind = a.optString("kind", "video").trim().toLowerCase(java.util.Locale.ROOT);
                if (kind.contains("music") && kind.contains("video")) return media.musicVideo(a.optString("prompt", a.optString("video_prompt", "")), a.optString("song_prompt", ""), a.optInt("seconds", 10));
                if (kind.contains("song") || kind.contains("music")) return media.song(a.getString("prompt"), a.optInt("seconds", 15));
                return media.video(a.getString("prompt"));
            }
            case "make_song": return media.song(a.getString("prompt"), a.optInt("seconds", 15));
            case "post_video": return social.toolPost(a.optString("platform", ""), a.optString("file", ""), a.optString("caption", ""));
            case "make_video": return media.video(a.getString("prompt"));
            case "make_music_video": return media.musicVideo(a.getString("video_prompt"), a.optString("song_prompt", ""), a.optInt("seconds", 10));
            case "bluetooth_audio": return bluetooth(a.optString("action", "list"), a.optBoolean("confirmed", false));
            case "list_apps": return apps.installedList();
            case "open_app": return apps.open(a.getString("name"), a.optBoolean("confirmed", false));
            case "send_to_app": return apps.send(a.optString("app", ""), a.optString("path", ""), a.optString("text", ""), a.optBoolean("confirmed", false));
            case "play_store_page": return apps.playStore(a.getString("name"), a.optBoolean("confirmed", false));
            case "propose_self_change": return selfChange.propose(a);
            default: {
                String r = web.run(name, a);
                if (r == null) r = liveStudio.run(name, a);
                if (r == null) r = tracker.run(name, a);
                if (r == null) r = fixIt.run(name, a);
                if (r == null) r = machines.run(name, a);
                if (r == null) r = offline.run(name, a);
                if (r == null) r = store.run(name, a);
                if (r == null) r = swarm.run(name, a);
                if (r == null) r = history.run(name, a);
                if (r == null) r = studio.run(name, a);
                if (r == null) r = cameras.run(name, a);
                if (r == null) r = glasses.run(name, a);
                return r != null ? r : listening.run(name, a);
            }
        }
    }

    private String bluetooth(String action, boolean confirmed) {
        if (!BluetoothAudio.allowed(a)) {
            PermissionCenter.ensure(a, new String[]{"android.permission.BLUETOOTH_CONNECT"}, () -> host.status("Bluetooth allowed"), null);
            return "Android is asking the user to allow Nearby devices (Bluetooth). Ask them to tap Allow, then try again.";
        }
        if ("list".equalsIgnoreCase(action)) return BluetoothAudio.pairedList(a);
        if (!confirmed) return "Not switched. Ask the user first, then call again with confirmed=true.";
        return BluetoothAudio.route(a, prefs, action);
    }

    private String mode(String mode, boolean stop) {
        String m = mode == null ? "" : mode.toLowerCase(java.util.Locale.ROOT);
        a.runOnUiThread(() -> {
            switch (m) {
                case "screen_share":
                    if (stop) { if (screen.running()) screen.stop(); }
                    else screen.start("Sharing your screen with her", null, null);
                    break;
                case "game_coach": if (stop) coach.stop(); else coach.menu(); break;
                case "watch_surroundings": if (stop) hazard.stop(); else if (!hazard.running()) hazard.toggle(); break;
                case "vr": if (stop) vr.stop(); else vr.start(); break;
                case "tv": if (stop) projection.stop(); else projection.menu(); break;
                case "cameras": if (stop) cameras.watch.stopAll(); else cameras.page(); break;
                case "wyze": if (!stop) cameras.wyze.page(); break;
                case "glasses": if (!stop) glasses.page(); break;
                case "store": if (!stop) store.page(); break;
                case "swarm": case "business_swarm": case "agents": if (!stop) swarm.page(); break;
                case "app_links": if (!stop) store.links.page(); break;
                case "history": if (!stop) history.page(); break;
                case "studio": if (!stop) studio.page(); break;
                case "social": if (!stop) social.page(); break;
                case "fixit": case "fix_it": if (stop) fixIt.stopWalk(); else fixIt.page(); break;
                case "machines": if (!stop) machines.page(); break;
                case "offline": if (!stop) offline.page(); break;
                case "browser": if (!stop) web.browser.open(null); break;
                case "investigate": if (!stop) web.investigate.page(); break;
                case "live_studio": case "studio_live": case "livestream": if (stop) liveStudio.confirmStop(); else liveStudio.page(); break;
                case "tracker": case "conversation_tracker": case "sit_in": if (stop) tracker.stop(); else tracker.start(); break;
                default: break;
            }
        });
        return stop ? "Stopped " + m + "." : "Started " + m + "; the phone shows a screen for the user to confirm or choose.";
    }

    /** 3.9: spoken commands handled on the phone first (work without an AI key). Her reply, or null. */
    /** v4.9.27: voice/chat access to Skills, n8n & Dev Lab and saved skill trigger phrases. */
    volatile boolean skipSkillIntercept;

    /** Sends a skill prompt to the assistant without re-triggering skill interception. */
    void sendSkillToAssistant(String prompt) {
        a.runOnUiThread(() -> {
            if (a instanceof MainActivity && ((MainActivity) a).live != null) { skipSkillIntercept = true; ((MainActivity) a).live.typed(prompt); }
        });
    }

    /** v4.9.32: "give me a daily report" / "daily briefing" / "schedule a daily report at 7" - saves the real schedule and posts today's report now. */
    String dailyReportIntercept(String heard) {
        if (DailyReport.isStop(heard)) {
            DailyReport.cancel(a);
            return "Daily Report is turned off.";
        }
        if (!DailyReport.isRequest(heard)) return null;
        DailyReport.Store st = DailyReport.prefs(a);
        int[] t = DailyReport.parseTime(heard);
        boolean already = st.getBool(DailyReport.K_ENABLED, false);
        if (t != null) DailyReport.schedule(st, t[0], t[1]);
        else if (!already) DailyReport.schedule(st, 8, 0);
        else st.putBool(DailyReport.K_ENABLED, true);
        DailyReport.arm(a);
        new Thread(() -> {
            String r = DailyReport.deliver(a, "chat");
            host.postChatMessage("CallVars", r);
        }).start();
        return "Daily Report is set for every day at " + DailyReport.timeText(st) + ". Here is today's Daily Report, coming right below.";
    }

    /** v4.9.32: "find leads: plumbers in Dallas" - real businesses with contact enrichment. */
    String leadsIntercept(String heard) {
        String[] q = LeadEnricher.request(heard);
        if (q == null) return null;
        final String what = q[0], where = q[1];
        new Thread(() -> {
            String r;
            try { r = LeadEnricher.format(what, where, LeadEnricher.find(what, where, 20)); }
            catch (Exception e) { r = "Lead search failed: " + e.getMessage(); }
            try {
                java.io.File dir = new java.io.File(host.tools().workspace(), "leads");
                dir.mkdirs();
                java.nio.file.Files.write(new java.io.File(dir, "leads-" + (what + "-" + where).replaceAll("[^A-Za-z0-9]+", "-") + ".txt").toPath(), r.getBytes("UTF-8"));
            } catch (Exception ignored) { }
            host.postChatMessage("CallVars", r);
        }).start();
        return "Finding " + what + " leads near " + where + " now, and checking each one's website and contact pages for real phone numbers and emails. The list comes right below.";
    }

    /** v4.9.32: instant chat/voice access to Terminal, Kernel & Switch Server, Open & Tap-Through Browser, and key getting. */
    String terminalBrowserIntercept(String heard) {
        String key = ScreenIntents.keyRequest(heard);
        if (key != null) {
            final String svc = key;
            a.runOnUiThread(() -> agentBrowser.getKey(svc));
            String[] p = ScreenIntents.portal(svc);
            return p != null ? "Opening the " + p[0] + " API key page in my Open & Tap-Through Browser and going to its API Keys section. If it asks you to sign in, do that right there; when the key shows or is copied, tap Capture & Save Key to CallVars and I save it to My Keys & Health."
                    : "Opening my Open & Tap-Through Browser to get " + (svc.isEmpty() ? "the" : "the " + svc) + " API key. Tell me which service if I don't have its key page, and when the key shows or is copied, tap Capture & Save Key to CallVars.";
        }
        ScreenIntents.Intent t = ScreenIntents.terminal(heard);
        if (t != null) {
            if ("run".equals(t.mode)) {
                final String cmd = restoreCommand(heard, t.arg);
                a.runOnUiThread(() -> terminalHubUi().show(null, null));
                new Thread(() -> {
                    String out = terminalHubUi().runForAi(cmd);
                    host.postChatMessage("Terminal", "$ " + cmd + "\n" + out);
                }).start();
                return "Running " + cmd + " in my Terminal now. The output shows on the Terminal screen and in chat.";
            }
            final String sw = "switch".equals(t.mode) ? t.arg : null;
            a.runOnUiThread(() -> terminalHubUi().show(sw, null));
            if ("switch".equals(t.mode)) {
                if (sw != null && !sw.isEmpty()) return "Switched to " + TerminalEngine.label(sw) + " and opened my Terminal, Kernel & Server screen.";
                return "Opened my Terminal, Kernel & Server screen. The Switch Server bar at the top switches between Local Phone Kernel, CallVars Server 1, CallVars Server 2, NGINX Load Balancer, Termux Local and Custom Server URL.";
            }
            return "Opened my Terminal, Kernel & Server screen. Active server: " + TerminalEngine.label(terminalHubUi().engine.active()) + ".";
        }
        ScreenIntents.Intent b = ScreenIntents.browser(heard);
        if (b != null) {
            if ("browse".equals(b.mode)) {
                final String u = b.arg;
                new Thread(() -> agentBrowser.open(u)).start();
                return "Opening " + u + " in my Open & Tap-Through Browser.";
            }
            if ("tap".equals(b.mode)) {
                final String goal = b.arg;
                a.runOnUiThread(() -> agentBrowser.showTapThrough(null));
                agentBrowser.startTapThrough(goal);
                return "Opening my Open & Tap-Through Browser and doing it now: " + goal + ".";
            }
            a.runOnUiThread(() -> agentBrowser.showTapThrough(null));
            return "Opened my Open & Tap-Through Browser. You can tap, scroll and type yourself, or tell me what to do on the page and I'll tap through it.";
        }
        return null;
    }

    /** Keeps shell punctuation (-, /, quotes) that the intent normalizer may have dropped. */
    static String restoreCommand(String heard, String fallback) {
        if (heard == null) return fallback;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)\b(?:run|execute|type)\s+(.+?)\s+(?:in|on|inside)\s+(?:the\s+|your\s+|my\s+)?(?:terminal|shell|command prompt|kernel)").matcher(heard);
        if (m.find()) return m.group(1).trim();
        m = java.util.regex.Pattern.compile("(?i)^\s*(?:terminal|shell|command prompt)[:,]?\s+(?:run\s+)?(.+)$").matcher(heard);
        if (m.find()) return m.group(1).trim();
        return fallback;
    }

    /** v4.9.33: voice/chat access to the EUV Lithography Hub. */
    String euvHubIntercept(String heard) {
        String tab = EuvEngine.hubTabForPhrase(heard);
        if (tab == null) return null;
        final String t = tab;
        a.runOnUiThread(() -> euvHubUi().show(t));
        return "Opened the EUV Lithography Hub" + ("machine".equals(tab) ? " on the EUV Machine Console (physics digital model)." : "wafer".equals(tab) ? " on the Wafer & Reticle Die Map." : ".");
    }

    /** v4.9.31: voice/chat access to Trading & Odds Hub (Kalshi + BetMGM). */
    String tradingHubIntercept(String heard) {
        String h = heard == null ? "" : heard.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
        if (h.isEmpty() || !h.matches(".*\\b(open|show|go to|launch|start)\\b.*\\b(trading hub|trading and odds hub|trading odds hub|odds hub|kalshi|kalshi bot|kalshi trading bot|betmgm|bet mgm|odds scanner)\\b.*")) return null;
        String tab = tradingHubTab(h);
        a.runOnUiThread(() -> tradingHubUi().show(tab));
        return "Opened Trading & Odds Hub (Kalshi + BetMGM).";
    }

    static String tradingHubTab(String h) {
        return h.matches(".*\\b(betmgm|bet mgm|odds scanner)\\b.*") && !h.contains("kalshi") ? "betmgm" : "kalshi";
    }

    /** v4.9.29: voice/chat access to Pro Suite (Docs, Grants, SpaceX & Lab). */
    String proSuiteIntercept(String heard) {
        String h = heard == null ? "" : heard.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
        if (h.isEmpty() || !h.matches(".*\\b(open|show|go to|launch|start)\\b.*\\b(pro suite|documents?|docs|word doc|spreadsheet|paystub|pay stub|grants?|grant finder|astrology|horoscope|natal chart|spacex|space x|public cams?|public cameras|webcams?|internet protocols?|protocols toolkit|drone link|drone)\\b.*")) return null;
        String tab = proSuiteTab(h);
        a.runOnUiThread(() -> proSuiteUi().show(tab));
        return "Opened Pro Suite (Docs, Grants, SpaceX & Lab).";
    }

    static String proSuiteTab(String h) {
        if (h.matches(".*\\b(grants?|grant finder)\\b.*")) return "grants";
        if (h.matches(".*\\b(astrology|horoscope|natal chart)\\b.*")) return "astro";
        if (h.matches(".*\\b(spacex|space x)\\b.*")) return "spacex";
        if (h.matches(".*\\b(public cams?|public cameras|webcams?)\\b.*")) return "cams";
        if (h.matches(".*\\b(internet protocols?|protocols toolkit)\\b.*")) return "net";
        if (h.matches(".*\\b(drone link|drone)\\b.*")) return "drone";
        return "docs";
    }

    /** v4.9.28: voice/chat access to Media Machine & Meme Studio. */
    String mediaMachineIntercept(String heard) {
        String h = heard == null ? "" : heard.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\s+", " ").trim();
        if (h.isEmpty() || !h.matches(".*\b(open|show|go to|launch|start)\b.*\b(media machine|meme studio|meme maker|memes?|creditless video|free video maker|free video)\b.*")) return null;
        String tab = h.matches(".*\bmemes?\b.*") ? "meme" : h.contains("media machine") ? "shelf" : "video";
        a.runOnUiThread(() -> mediaMachineUi().show(tab));
        return "Opened Media Machine & Meme Studio.";
    }

    String skillsDevIntercept(String heard) {
        String h = heard == null ? "" : heard.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\s+", " ").trim();
        if (h.isEmpty()) return null;
        if (h.matches(".*\\b(open|show|go to)\\b.*\\b(skills lab|skills n8n dev lab|dev lab|n8n|key generator|github repos?|teachable skills)\\b.*")) {
            String tab = h.contains("n8n") ? "n8n" : h.contains("key generator") ? "keys" : h.contains("github") ? "repos" : "skills";
            a.runOnUiThread(() -> skillsDevUi().show(tab));
            return "Opened Skills, n8n & Dev Lab.";
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(?:please )?(?:run|start|do) (?:my |the )?skill (.+)$").matcher(h);
        SkillsDevUi ui = null;
        try {
            SkillsEngine e = skillsDevUi().engine; e.load();
            SkillsEngine.Skill s = null;
            if (m.matches()) s = e.findByName(m.group(1).replaceAll(" skill$", ""));
            if (s == null) s = e.matchTrigger(h);
            if (s != null) {
                if (s.steps.isEmpty()) return "The skill " + s.name + " has no steps yet.";
                e.logRun(s, "voice/chat");
                sendSkillToAssistant(SkillsEngine.runPrompt(s));
                return "Running skill " + s.name + ".";
            }
            if (m.matches()) return "I could not find a saved skill called " + m.group(1) + ". Open More, Skills, n8n & Dev Lab to see your skills.";
        } catch (Exception ignored) { }
        return null;
    }

    String intercept(String heard) {
        // v4.9.34: never let short voice-command screen-routing regexes hijack pasted scripts or long chat messages.
        if (ScreenIntents.isLikelyLongContentOrScript(heard)) return null;
        // v4.9.32: terminal / browser / key fast paths first, so these requests always open the right screen.
        String dr = dailyReportIntercept(heard);
        if (dr != null) return dr;
        String ld = leadsIntercept(heard);
        if (ld != null) return ld;
        String v432 = terminalBrowserIntercept(heard);
        if (v432 != null) return v432;
        String euv = euvHubIntercept(heard);   // v4.9.33
        if (euv != null) return euv;
        String h = heard == null ? "" : heard.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
        if (h.split(" ").length <= 8 && h.matches(".*\\b(show|open|see|pull up|bring up)\\b.*\\bwyze\\b.*")) {
            a.runOnUiThread(cameras.wyze::page);
            return "Here are your Wyze cameras.";
        }
        if (skipSkillIntercept) skipSkillIntercept = false;
        else {
        String th = tradingHubIntercept(heard);
        if (th != null) return th;
        String ps = proSuiteIntercept(heard);
        if (ps != null) return ps;
        String mm = mediaMachineIntercept(heard);
        if (mm != null) return mm;
        String sd = skillsDevIntercept(heard);
        if (sd != null) return sd;
        }
        String ls = liveStudio.intercept(heard);   // 4.4: studio commands first while it's open or live
        if (ls != null) return ls;
        String tr = tracker.intercept(h);
        if (tr != null) return tr;
        String lk = links.intercept(h, web::openBrowser);
        if (lk != null) return lk;
        String wb = web.intercept(heard);
        if (wb != null) return wb;
        if (h.matches(".*\\b(bidirectional|dual|both|front and back)\\b.*\\bcamera\\b.*") || h.matches(".*\\blook both ways\\b.*")) {
            bidirCamera.open(BidirectionalCamera.Mode.BIDIRECTIONAL);
            return "Opening the Bidirectional Camera (front and back).";
        }
        if (h.matches(".*\\b(flip|switch|swap)\\b.*\\bcamera\\b.*")) {
            bidirCamera.flip();
            return "Flipped the camera.";
        }
        if (h.split(" ").length <= 12 && h.matches(".*\\b(open|go to|show|take me to)\\b.*\\b(settings|key vault|keys|live studio|social videos|history|browser|store|fix it|machines|offline)\\b.*")) {
            String target = (h.contains("key vault") || h.matches(".*\\b(api )?keys\\b.*")) ? "key_vault" : h.contains("settings") ? "settings"
                    : h.contains("live studio") ? "live_studio" : h.contains("social") ? "social_videos"
                    : h.contains("history") ? "history" : h.contains("browser") ? "browser"
                    : h.contains("store") ? "store" : h.contains("fix") ? "fixit"
                    : h.contains("machines") ? "machines" : "offline";
            return nav.navigate(target, "");
        }
        if (h.contains("hubspot") && (h.contains("dev") || h.contains("account") || h.contains("set up") || h.contains("setup") || h.contains("create"))) {
            new Thread(() -> commander.execute(heard, "hubspot_dev_setup", "https://developers.hubspot.com/get-started")).start();
            return "Leading the Browser Agent and CRM Bot now — opening HubSpot Developer setup live on screen.";
        }
        String sw = swarm.intercept(heard);
        if (sw != null) return sw;
        String st = store.intercept(heard == null ? "" : heard.toLowerCase(java.util.Locale.ROOT).replace("\u2019", "'"));
        if (st != null) return st;
        String hi = history.intercept(heard == null ? "" : heard.toLowerCase(java.util.Locale.ROOT).replace("\u2019", "'"));
        if (hi != null) return hi;
        String cs = studio.intercept(heard == null ? "" : heard.toLowerCase(java.util.Locale.ROOT));
        if (cs != null) return cs;
        return listening.intercept(heard);
    }

    /** 4.0: opens the screen a notification points at. True when handled. */
    boolean openFromIntent(android.content.Intent i) {
        String page = i.getStringExtra(StorePolicy.EXTRA_OPEN);
        if (page == null) return false;
        i.removeExtra(StorePolicy.EXTRA_OPEN);
        a.getWindow().getDecorView().post(() -> store.open(page));
        return true;
    }

    /** Added to her instructions every turn. */
    String promptNote() {
        StringBuilder sb = new StringBuilder(" Newer abilities: see the user's screen when they share it, coach games, warn about dangers "
                + "around them, VR and TV modes, run commands on their own machines over SSH, make songs and videos with their Replicate "
                + "account, open other apps and send them files, switch call audio to Bluetooth, and propose changes to your own code. "
                + "When the user says help or asks how something works, use app_help. ");
        sb.append("Running commands on their machines, generating paid media, opening or sending to other apps, and proposing code "
                + "changes always need the user's yes first; for SSH, paid media and code changes they also tap to approve on screen. ");
        sb.append("You track your own keys: for \"take stock of your keys\", \"list my keys\", \"what keys do I have\" or \"which keys need renewal\" call manage_keys with action list; "
                + "for \"do I need a key for\" call manage_keys with action check_for_task; open My Keys & Health with navigate_app key_inventory. Never say or show a full key, only its last 4 characters. ");
        sb.append(screen.promptNote());
        sb.append(listening.promptNote());
        sb.append(cameras.promptNote());
        sb.append(glasses.promptNote());
        sb.append(store.promptNote());
        sb.append(" CAN-DO AGENT COMMANDER & SELF-INTELLIGENCE RULE: NEVER say 'I can\'t do that', 'I can\'t navigate a browser', or 'I can\'t set up a HubSpot developer account'. "
                + "You are the Swarm Commander and Autonomous Browser Agent: drive websites live with browser_open / browser_inspect / browser_click / browser_type / browser_scroll / browser_back, "
                + "lead specialist bots with command_swarm(goal), and for any sensitive/external action pop the 1-tap permission card (request_permission) and execute immediately once approved. "
                + "Before claiming any limitation, call inspect_app_state() to audit your own wired tools and pick the smartest route automatically (e.g. drive the website via AgentBrowser or call run_real_webhook when no dedicated API exists); if a genuine native code gap exists, name the exact missing class/connector instead of giving a generic refusal. ");
        sb.append(" YOU DO IT RULE: Whenever the user says \"You do it\", \"do it for me\", \"fill it out\", \"navigate it yourself\", or gives you information to enter on a website, call you_do_it_browser immediately with the goal and any non-secret info they gave, instead of telling the user where to click. Never pass passwords to it. ");
        sb.append(" AUTO-FETCH KEYS RULE: When the user asks to set up or connect Plaid, Mercury, Stripe, HubSpot, Twilio, Vapi, Resend, SendGrid, GitHub, Cloudinary, Gmail, Salesforce or a webhook, call auto_fetch_connection_keys(provider) immediately so the Browser Agent opens the real dashboard and captures the keys. Do not ask the user to copy-paste fields by hand; pause only for their sign-in, 2FA or CAPTCHA. ");
        sb.append(" API HUB, LIVE STREAM WIZARD & HYPERLINK RULE: You know all 34 built-in APIs & LLM/Video gateways (discover_apis, setup_api_provider) "
                + "and can auto-configure all 9 Live Studio platforms (check_livestream_readiness, setup_livestream). "
                + "Whenever sharing ANY URL or setup link, ALWAYS format it as a clickable Markdown hyperlink [Clear Label](https://...) so the user can tap it directly into the Agent Browser. ");
        sb.append(" STRICT NAVIGATION & CAMERA RULE: You can directly navigate ANY screen in CallVars using navigate_app(screen) "
                + "and see live app state with inspect_app_state(). NEVER tell the user 'tap three dots', 'go look in Settings', or "
                + "'open the menu' when you can navigate there yourself — ALWAYS call navigate_app immediately! "
                + "You also control the real Bidirectional Camera (front + back dual view) via camera_control(mode). ");
        sb.append(swarm.promptNote());
        sb.append(history.promptNote());
        sb.append(studio.promptNote());
        sb.append(web.promptNote());
        sb.append(liveStudio.promptNote());
        sb.append(tracker.promptNote());
        sb.append(" Links he types in chat are opened and read for you automatically before you answer (pages, YouTube title/description/"
                + "transcript when available, pictures as images); if he says \"open that link\" it opens in the in-app browser.");
        sb.append(fixIt.promptNote());
        sb.append(machines.promptNote());
        sb.append(offline.promptNote());
        if (hazard.running()) sb.append(" Watch my surroundings is on: hazard warnings are spoken automatically.");
        if (coach.running()) sb.append(" Game coach is on: you give tips automatically, and you can still hear the user while their game is in front; keep chat short.");
        return sb.toString();
    }
}
