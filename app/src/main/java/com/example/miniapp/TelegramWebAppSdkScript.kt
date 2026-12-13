package com.example.miniapp

import org.json.JSONArray
import org.json.JSONObject

/**
 * Generates the official Telegram Mini Apps JavaScript SDK (Bot API 9.0 compatible)
 * supporting window.Telegram.WebApp, window.Telegram.WebView, window.KuoteX.WebApp,
 * CSS theme/viewport/safe-area variables, and two-way event dispatching.
 */
object TelegramWebAppSdkScript {

    fun buildSdkScript(
        colorScheme: String,
        themeParams: MiniAppThemeParams,
        viewportHeightPx: Float,
        isExpanded: Boolean,
        isFullscreen: Boolean,
        safeArea: MiniAppSafeAreaInset,
        contentSafeArea: MiniAppSafeAreaInset,
        allowedOrigins: Collection<String>? = null,
        initBundle: MiniAppInitBundle? = null,
        isGame: Boolean = false,
        gameContext: MiniAppGameContext? = null
    ): String {
        val scopedInitBundle = initBundle.takeIf { !allowedOrigins.isNullOrEmpty() }
        val escapedInitData = JSONObject.quote(scopedInitBundle?.rawInitData.orEmpty())
        val unsafeInitDataJson = JSONObject.quote(scopedInitBundle?.initDataUnsafeJson ?: "{}")
        val originsArrayLiteral = allowedOrigins?.let { list -> JSONArray(list.distinct()).toString() } ?: "null"
        val themeJson = themeParams.toJson().toString()
        val safeJson = safeArea.toJson().toString()
        val contentSafeJson = contentSafeArea.toJson().toString()
        val colorSchemeLit = JSONObject.quote(colorScheme)
        val gameContextLiteral = gameContext?.takeIf { scopedInitBundle != null }?.toJsJson()?.toString() ?: "null"

        return """
(function() {
  var allowedOrigins = $originsArrayLiteral;
  if (window !== window.top ||
      (allowedOrigins !== null && allowedOrigins.indexOf(window.location.origin) === -1)) return;
  var rawInitData = $escapedInitData;
  var parsedUnsafeInitData = {};
  try { parsedUnsafeInitData = JSON.parse($unsafeInitDataJson); } catch (e) {}
  var existingSdk = window.__kuotexTelegramWebAppInitialized;
  if (existingSdk) {
    existingSdk.setInitData(rawInitData, parsedUnsafeInitData, $gameContextLiteral);
    existingSdk.connect();
    return;
  }

  var eventHandlers = {};
  var callbackRegistry = {};
  var mainClickHandlers = [];
  var secondaryClickHandlers = [];
  var backClickHandlers = [];
  var settingsClickHandlers = [];

  function emitLocalEvent(eventType, eventData) {
    var list = eventHandlers[eventType];
    if (Array.isArray(list)) {
      list.slice().forEach(function(fn) {
        try { fn(eventData); } catch (e) { console.error('[TGWebApp]', e); }
      });
    }
    if (eventType === 'mainButtonClicked') {
      mainClickHandlers.slice().forEach(function(fn) { try { fn(); } catch (e) {} });
    } else if (eventType === 'secondaryButtonClicked') {
      secondaryClickHandlers.slice().forEach(function(fn) { try { fn(); } catch (e) {} });
    } else if (eventType === 'backButtonClicked') {
      backClickHandlers.slice().forEach(function(fn) { try { fn(); } catch (e) {} });
    } else if (eventType === 'settingsButtonClicked') {
      settingsClickHandlers.slice().forEach(function(fn) { try { fn(); } catch (e) {} });
    }
  }

  function applyThemeCss(tp, scheme) {
    var root = document.documentElement;
    if (!root || !tp) return;
    Object.keys(tp).forEach(function(key) {
      var cssVar = '--tg-theme-' + key.replace(/_/g, '-');
      if (tp[key]) root.style.setProperty(cssVar, tp[key]);
    });
    root.style.setProperty('--tg-color-scheme', scheme || 'dark');
  }

  function applyLayoutCss(vpHeight, safe, contentSafe) {
    var root = document.documentElement;
    if (!root) return;
    if (typeof vpHeight === 'number' && vpHeight > 0) {
      root.style.setProperty('--tg-viewport-height', vpHeight + 'px');
      root.style.setProperty('--tg-viewport-stable-height', vpHeight + 'px');
    }
    if (safe) {
      root.style.setProperty('--tg-safe-area-inset-top', (safe.top || 0) + 'px');
      root.style.setProperty('--tg-safe-area-inset-bottom', (safe.bottom || 0) + 'px');
      root.style.setProperty('--tg-safe-area-inset-left', (safe.left || 0) + 'px');
      root.style.setProperty('--tg-safe-area-inset-right', (safe.right || 0) + 'px');
    }
    if (contentSafe) {
      root.style.setProperty('--tg-content-safe-area-inset-top', (contentSafe.top || 0) + 'px');
      root.style.setProperty('--tg-content-safe-area-inset-bottom', (contentSafe.bottom || 0) + 'px');
      root.style.setProperty('--tg-content-safe-area-inset-left', (contentSafe.left || 0) + 'px');
      root.style.setProperty('--tg-content-safe-area-inset-right', (contentSafe.right || 0) + 'px');
    }
  }

  var nativeBridge = window.KuoteXNative || null;
  var fallbackPort = null;
  var bridgeReady = false;
  var queuedMessages = [];
  var gameContext = $gameContextLiteral;
  var gameHandlers = Object.create(null);

  function postEvent(eventType, eventData) {
    var payload = eventData || {};
    var message = JSON.stringify({eventType: String(eventType), payload: payload});
    if (bridgeReady) {
      (fallbackPort || nativeBridge).postMessage(message);
      return;
    }
    if (queuedMessages.length < 100) queuedMessages.push(message);
  }

  function postSerializedEvent(eventType, eventData) {
    var payload = eventData;
    if (typeof payload === 'string') {
      try { payload = JSON.parse(payload); } catch (e) { payload = {}; }
    }
    postEvent(eventType, payload);
  }

  function setInitData(data, unsafeData, context) {
    if (data && !WebApp.initData) {
      WebApp.initData = data;
      WebApp.initDataUnsafe = unsafeData;
      emitLocalEvent('initDataChanged', {});
    }
    if ($isGame && !gameContext && context) {
      gameContext = context;
      receiveGameEvent('game_context_changed', gameContext);
    }
  }

  function connectToNative() {
    if (fallbackPort) return;
    nativeBridge = window.KuoteXNative || null;
    if (!nativeBridge || typeof nativeBridge.postMessage !== 'function') return;
    nativeBridge.onmessage = receiveBridgeMessage;
    nativeBridge.postMessage('kuotex_bridge_ready');
  }

  function receiveBridgeMessage(event) {
    var packet;
    try { packet = JSON.parse(event.data); } catch (e) { return; }
    if (packet.type === 'init') {
      setInitData(packet.initData, packet.initDataUnsafe, packet.gameContext);
      bridgeReady = true;
      var transport = fallbackPort || nativeBridge;
      queuedMessages.forEach(function(message) { transport.postMessage(message); });
      queuedMessages = [];
    } else if (packet.type === 'event') {
      WebView.receiveEvent(packet.eventType, packet.payload);
      var telegramWebView = window.Telegram && window.Telegram.WebView;
      if (telegramWebView && telegramWebView !== WebView && typeof telegramWebView.receiveEvent === 'function') {
        telegramWebView.receiveEvent(packet.eventType, packet.payload);
      }
      if ($isGame) receiveGameEvent(packet.eventType, packet.payload);
    }
  }

  function getGameInitParams() {
    function decode(value) {
      try { return decodeURIComponent(value.replace(/\+/g, ' ')); } catch (e) { return value; }
    }
    var hash = window.location.hash.slice(1);
    var params = Object.create(null);
    var queryIndex = hash.indexOf('?');
    if (queryIndex >= 0) {
      params._path = decode(hash.slice(0, queryIndex));
      hash = hash.slice(queryIndex + 1);
    } else if (hash && hash.indexOf('=') < 0) {
      params._path = decode(hash);
      hash = '';
    }
    new URLSearchParams(hash).forEach(function(value, key) { params[key] = value; });
    return Object.assign(params, gameContext);
  }

  function receiveGameEvent(type, data) {
    var handlers = gameHandlers[type] || [];
    handlers.slice().forEach(function(fn) {
      try { fn(type, data); } catch (e) { console.error('[TelegramGameProxy]', e); }
    });
  }

  function shareGameScore() {
    if (window.navigator.userActivation && !window.navigator.userActivation.isActive) return;
    postEvent('share_score', {});
  }

  function setGameScore(score) {
    if (!Number.isInteger(score) || score < 0 || score > 2147483647) {
      throw new TypeError('Score must be an integer from 0 to 2147483647');
    }
    postEvent('set_game_score', {score: score});
  }

  function attachFallbackPort(event) {
    // Native WebView messages have no source window or origin.
    if (!event.isTrusted || event.source !== null || event.origin !== '' || !event.ports.length ||
        event.data !== 'kuotex_bridge_port') return;

    if (fallbackPort) fallbackPort.close();
    fallbackPort = event.ports[0];
    bridgeReady = false;
    fallbackPort.onmessage = receiveBridgeMessage;
    fallbackPort.postMessage('kuotex_bridge_ready');
  }

  function makeStorageReqId(prefix) {
    return prefix + '_' + Date.now() + '_' + Math.floor(Math.random() * 100000);
  }

  var initialTheme = $themeJson;
  var initialSafe = $safeJson;
  var initialContentSafe = $contentSafeJson;
  var initDataUnsafeObj = parsedUnsafeInitData;

  function createBottomButton(isSecondary) {
    var eventName = isSecondary ? 'web_app_setup_secondary_button' : 'web_app_setup_main_button';
    var handlers = isSecondary ? secondaryClickHandlers : mainClickHandlers;
    var btn = {
      type: isSecondary ? 'secondary' : 'main',
      text: isSecondary ? 'Cancel' : 'Continue',
      color: isSecondary ? initialTheme.secondary_bg_color : initialTheme.button_color,
      textColor: isSecondary ? initialTheme.text_color : initialTheme.button_text_color,
      isVisible: false,
      isActive: true,
      isProgressVisible: false,
      hasShineEffect: false,
      position: 'left',
      setText: function(text) {
        btn.text = String(text || '');
        btn._sync();
        return btn;
      },
      onClick: function(cb) {
        if (typeof cb === 'function' && handlers.indexOf(cb) === -1) handlers.push(cb);
        return btn;
      },
      offClick: function(cb) {
        var idx = handlers.indexOf(cb);
        if (idx !== -1) handlers.splice(idx, 1);
        return btn;
      },
      show: function() { btn.isVisible = true; btn._sync(); return btn; },
      hide: function() { btn.isVisible = false; btn._sync(); return btn; },
      enable: function() { btn.isActive = true; btn._sync(); return btn; },
      disable: function() { btn.isActive = false; btn._sync(); return btn; },
      showProgress: function(leaveActive) {
        btn.isProgressVisible = true;
        if (!leaveActive) btn.isActive = false;
        btn._sync();
        return btn;
      },
      hideProgress: function() { btn.isProgressVisible = false; btn._sync(); return btn; },
      setParams: function(params) {
        if (!params || typeof params !== 'object') return btn;
        if (params.text !== undefined) btn.text = String(params.text);
        if (params.color !== undefined) btn.color = String(params.color);
        if (params.text_color !== undefined) btn.textColor = String(params.text_color);
        if (params.is_active !== undefined) btn.isActive = Boolean(params.is_active);
        if (params.is_visible !== undefined) btn.isVisible = Boolean(params.is_visible);
        if (params.is_progress_visible !== undefined) btn.isProgressVisible = Boolean(params.is_progress_visible);
        if (params.has_shine_effect !== undefined) btn.hasShineEffect = Boolean(params.has_shine_effect);
        if (isSecondary && params.position !== undefined) btn.position = String(params.position);
        btn._sync();
        return btn;
      },
      _sync: function() {
        postEvent(eventName, {
          is_visible: btn.isVisible,
          is_active: btn.isActive,
          is_progress_visible: btn.isProgressVisible,
          text: btn.text,
          color: btn.color,
          text_color: btn.textColor,
          has_shine_effect: btn.hasShineEffect,
          position: btn.position
        });
      }
    };
    return btn;
  }

  var MainButton = createBottomButton(false);
  var SecondaryButton = createBottomButton(true);

  var BackButton = {
    isVisible: false,
    onClick: function(cb) { if (typeof cb === 'function') backClickHandlers.push(cb); return BackButton; },
    offClick: function(cb) {
      var idx = backClickHandlers.indexOf(cb);
      if (idx !== -1) backClickHandlers.splice(idx, 1);
      return BackButton;
    },
    show: function() { BackButton.isVisible = true; postEvent('web_app_setup_back_button', { is_visible: true }); return BackButton; },
    hide: function() { BackButton.isVisible = false; postEvent('web_app_setup_back_button', { is_visible: false }); return BackButton; }
  };

  var SettingsButton = {
    isVisible: false,
    onClick: function(cb) { if (typeof cb === 'function') settingsClickHandlers.push(cb); return SettingsButton; },
    offClick: function(cb) {
      var idx = settingsClickHandlers.indexOf(cb);
      if (idx !== -1) settingsClickHandlers.splice(idx, 1);
      return SettingsButton;
    },
    show: function() { SettingsButton.isVisible = true; postEvent('web_app_setup_settings_button', { is_visible: true }); return SettingsButton; },
    hide: function() { SettingsButton.isVisible = false; postEvent('web_app_setup_settings_button', { is_visible: false }); return SettingsButton; }
  };

  var HapticFeedback = {
    impactOccurred: function(style) { postEvent('web_app_trigger_haptic_feedback', { type: 'impact', impact_style: style || 'medium' }); return HapticFeedback; },
    notificationOccurred: function(type) { postEvent('web_app_trigger_haptic_feedback', { type: 'notification', notification_type: type || 'success' }); return HapticFeedback; },
    selectionChanged: function() { postEvent('web_app_trigger_haptic_feedback', { type: 'selection_change' }); return HapticFeedback; }
  };

  function invokeStorage(method, params, cb) {
    var reqId = makeStorageReqId('st');
    if (typeof cb === 'function') callbackRegistry[reqId] = cb;
    postEvent('web_app_invoke_custom_method', { req_id: reqId, method: method, params: params || {} });
  }

  var CloudStorage = {
    setItem: function(key, value, cb) { invokeStorage('saveStorageValue', { key: String(key), value: String(value) }, cb); return CloudStorage; },
    getItem: function(key, cb) {
      invokeStorage('getStorageValues', { keys: [String(key)] }, function(err, values) {
        if (typeof cb === 'function') cb(err, err ? null : (values ? values[key] : ''));
      });
      return CloudStorage;
    },
    getItems: function(keys, cb) { invokeStorage('getStorageValues', { keys: Array.isArray(keys) ? keys.map(String) : [] }, cb); return CloudStorage; },
    removeItem: function(key, cb) { invokeStorage('deleteStorageValues', { keys: [String(key)] }, cb); return CloudStorage; },
    removeItems: function(keys, cb) { invokeStorage('deleteStorageValues', { keys: Array.isArray(keys) ? keys.map(String) : [] }, cb); return CloudStorage; },
    getKeys: function(cb) { invokeStorage('getStorageKeys', {}, cb); return CloudStorage; }
  };

  var DeviceStorage = {
    setItem: function(key, value, cb) { invokeStorage('saveDeviceStorageValue', { key: String(key), value: String(value) }, cb); return DeviceStorage; },
    getItem: function(key, cb) { invokeStorage('getDeviceStorageValue', { key: String(key) }, cb); return DeviceStorage; },
    removeItem: function(key, cb) { invokeStorage('deleteDeviceStorageValue', { key: String(key) }, cb); return DeviceStorage; },
    clear: function(cb) { invokeStorage('clearDeviceStorage', {}, cb); return DeviceStorage; }
  };

  var SecureStorage = {
    setItem: function(key, value, cb) { invokeStorage('saveSecureStorageValue', { key: String(key), value: String(value) }, cb); return SecureStorage; },
    getItem: function(key, cb) {
      invokeStorage('getSecureStorageValue', { key: String(key) }, function(err, res) {
        if (typeof cb === 'function') {
          if (res && typeof res === 'object' && 'value' in res) cb(err, res.value, Boolean(res.canRestore));
          else cb(err, res, false);
        }
      });
      return SecureStorage;
    },
    restoreItem: function(key, cb) { invokeStorage('restoreSecureStorageValue', { key: String(key) }, cb); return SecureStorage; },
    removeItem: function(key, cb) { invokeStorage('deleteSecureStorageValue', { key: String(key) }, cb); return SecureStorage; },
    clear: function(cb) { invokeStorage('clearSecureStorage', {}, cb); return SecureStorage; }
  };

  var BiometricManager = {
    isInited: false,
    isBiometricAvailable: false,
    biometricType: 'unknown',
    isAccessRequested: false,
    isAccessGranted: false,
    isBiometricTokenSaved: false,
    deviceId: '',
    init: function(cb) {
      if (typeof cb === 'function') callbackRegistry['bio_init'] = cb;
      postEvent('web_app_biometry_get_info', {});
      return BiometricManager;
    },
    requestAccess: function(params, cb) {
      if (typeof cb === 'function') callbackRegistry['bio_req'] = cb;
      postEvent('web_app_biometry_request_access', { reason: (params && params.reason) || '' });
      return BiometricManager;
    },
    authenticate: function(params, cb) {
      if (typeof cb === 'function') callbackRegistry['bio_auth'] = cb;
      postEvent('web_app_biometry_request_auth', { reason: (params && params.reason) || '' });
      return BiometricManager;
    },
    updateBiometricToken: function(token, cb) {
      if (typeof cb === 'function') callbackRegistry['bio_token'] = cb;
      postEvent('web_app_biometry_update_token', { token: String(token || '') });
      return BiometricManager;
    },
    openSettings: function() {
      postEvent('web_app_biometry_open_settings', {});
      return BiometricManager;
    }
  };

  var Accelerometer = {
    isStarted: false, x: 0, y: 0, z: 0,
    start: function(params, cb) {
      if (typeof cb === 'function') callbackRegistry['acc_start'] = cb;
      postEvent('web_app_start_accelerometer', { refresh_rate: (params && params.refresh_rate) || 1000 });
      return Accelerometer;
    },
    stop: function(cb) {
      if (typeof cb === 'function') callbackRegistry['acc_stop'] = cb;
      postEvent('web_app_stop_accelerometer', {});
      return Accelerometer;
    }
  };

  var Gyroscope = {
    isStarted: false, x: 0, y: 0, z: 0,
    start: function(params, cb) {
      if (typeof cb === 'function') callbackRegistry['gyro_start'] = cb;
      postEvent('web_app_start_gyroscope', { refresh_rate: (params && params.refresh_rate) || 1000 });
      return Gyroscope;
    },
    stop: function(cb) {
      if (typeof cb === 'function') callbackRegistry['gyro_stop'] = cb;
      postEvent('web_app_stop_gyroscope', {});
      return Gyroscope;
    }
  };

  var DeviceOrientation = {
    isStarted: false, absolute: false, alpha: 0, beta: 0, gamma: 0,
    start: function(params, cb) {
      if (typeof cb === 'function') callbackRegistry['ori_start'] = cb;
      postEvent('web_app_start_device_orientation', {
        refresh_rate: (params && params.refresh_rate) || 1000,
        need_absolute: Boolean(params && params.need_absolute)
      });
      return DeviceOrientation;
    },
    stop: function(cb) {
      if (typeof cb === 'function') callbackRegistry['ori_stop'] = cb;
      postEvent('web_app_stop_device_orientation', {});
      return DeviceOrientation;
    }
  };

  var LocationManager = {
    isInited: false, isLocationAvailable: false, isAccessRequested: false, isAccessGranted: false,
    init: function(cb) {
      if (typeof cb === 'function') callbackRegistry['loc_init'] = cb;
      postEvent('web_app_check_location', {});
      return LocationManager;
    },
    getLocation: function(cb) {
      if (typeof cb === 'function') callbackRegistry['loc_get'] = cb;
      postEvent('web_app_request_location', {});
      return LocationManager;
    },
    openSettings: function() {
      postEvent('web_app_open_location_settings', {});
      return LocationManager;
    }
  };

  var WebApp = {
    initData: rawInitData,
    initDataUnsafe: initDataUnsafeObj,
    version: '9.0',
    platform: 'android',
    colorScheme: $colorSchemeLit,
    themeParams: initialTheme,
    isActive: true,
    isExpanded: $isExpanded,
    viewportHeight: $viewportHeightPx,
    viewportStableHeight: $viewportHeightPx,
    headerColor: initialTheme.header_bg_color,
    backgroundColor: initialTheme.bg_color,
    bottomBarColor: initialTheme.bottom_bar_bg_color,
    isClosingConfirmationEnabled: false,
    isVerticalSwipesEnabled: true,
    isFullscreen: $isFullscreen,
    isOrientationLocked: false,
    safeAreaInset: initialSafe,
    contentSafeAreaInset: initialContentSafe,
    MainButton: MainButton,
    BottomButton: MainButton,
    SecondaryButton: SecondaryButton,
    BackButton: BackButton,
    SettingsButton: SettingsButton,
    HapticFeedback: HapticFeedback,
    CloudStorage: CloudStorage,
    DeviceStorage: DeviceStorage,
    SecureStorage: SecureStorage,
    BiometricManager: BiometricManager,
    Accelerometer: Accelerometer,
    Gyroscope: Gyroscope,
    DeviceOrientation: DeviceOrientation,
    LocationManager: LocationManager,

    isVersionAtLeast: function(ver) {
      var v1 = String(WebApp.version).split('.').map(Number);
      var v2 = String(ver || '0').split('.').map(Number);
      for (var i = 0; i < Math.max(v1.length, v2.length); i++) {
        var a = v1[i] || 0, b = v2[i] || 0;
        if (a > b) return true;
        if (a < b) return false;
      }
      return true;
    },
    setHeaderColor: function(color) {
      var resolved = color === 'bg_color' ? WebApp.themeParams.bg_color
        : color === 'secondary_bg_color' ? WebApp.themeParams.secondary_bg_color : String(color);
      WebApp.headerColor = resolved;
      postEvent('web_app_set_header_color', { color_key: String(color), color: resolved });
    },
    setBackgroundColor: function(color) {
      var resolved = color === 'bg_color' ? WebApp.themeParams.bg_color
        : color === 'secondary_bg_color' ? WebApp.themeParams.secondary_bg_color : String(color);
      WebApp.backgroundColor = resolved;
      postEvent('web_app_set_background_color', { color_key: String(color), color: resolved });
    },
    setBottomBarColor: function(color) {
      var resolved = color === 'bg_color' ? WebApp.themeParams.bg_color
        : color === 'secondary_bg_color' ? WebApp.themeParams.secondary_bg_color
        : color === 'bottom_bar_bg_color' ? WebApp.themeParams.bottom_bar_bg_color : String(color);
      WebApp.bottomBarColor = resolved;
      postEvent('web_app_set_bottom_bar_color', { color_key: String(color), color: resolved });
    },
    enableClosingConfirmation: function() {
      WebApp.isClosingConfirmationEnabled = true;
      postEvent('web_app_setup_closing_behavior', { need_confirmation: true });
    },
    disableClosingConfirmation: function() {
      WebApp.isClosingConfirmationEnabled = false;
      postEvent('web_app_setup_closing_behavior', { need_confirmation: false });
    },
    enableVerticalSwipes: function() {
      WebApp.isVerticalSwipesEnabled = true;
      postEvent('web_app_setup_swipe_behavior', { allow_vertical_swipe: true });
    },
    disableVerticalSwipes: function() {
      WebApp.isVerticalSwipesEnabled = false;
      postEvent('web_app_setup_swipe_behavior', { allow_vertical_swipe: false });
    },
    requestFullscreen: function() { postEvent('web_app_request_fullscreen', {}); },
    exitFullscreen: function() { postEvent('web_app_exit_fullscreen', {}); },
    lockOrientation: function() { WebApp.isOrientationLocked = true; postEvent('web_app_toggle_orientation_lock', { locked: true }); },
    unlockOrientation: function() { WebApp.isOrientationLocked = false; postEvent('web_app_toggle_orientation_lock', { locked: false }); },
    addToHomeScreen: function() { postEvent('web_app_add_to_home_screen', {}); },
    checkHomeScreenStatus: function(cb) {
      if (typeof cb === 'function') callbackRegistry['home_status'] = cb;
      postEvent('web_app_check_home_screen', {});
    },
    onEvent: function(eventType, cb) {
      if (typeof cb !== 'function') return;
      if (!eventHandlers[eventType]) eventHandlers[eventType] = [];
      if (eventHandlers[eventType].indexOf(cb) === -1) eventHandlers[eventType].push(cb);
    },
    offEvent: function(eventType, cb) {
      var list = eventHandlers[eventType];
      if (!list) return;
      var idx = list.indexOf(cb);
      if (idx !== -1) list.splice(idx, 1);
    },
    sendData: function(data) { postEvent('web_app_data_send', { data: String(data) }); },
    switchInlineQuery: function(query, chooseTypes) {
      postEvent('web_app_switch_inline_query', { query: String(query || ''), chat_types: chooseTypes || [] });
    },
    openLink: function(url, options) {
      postEvent('web_app_open_link', { url: String(url), try_instant_view: Boolean(options && options.try_instant_view) });
    },
    openTelegramLink: function(url) { postEvent('web_app_open_tg_link', { path_full: String(url) }); },
    openInvoice: function(url, cb) {
      if (typeof cb === 'function') callbackRegistry['invoice'] = cb;
      postEvent('web_app_open_invoice', { url: String(url) });
    },
    shareToStory: function(mediaUrl, params) {
      postEvent('web_app_share_to_story', { media_url: String(mediaUrl), text: params && params.text, widget_link: params && params.widget_link });
    },
    shareMessage: function(msgId, cb) {
      if (typeof cb === 'function') callbackRegistry['share_msg'] = cb;
      postEvent('web_app_send_prepared_message', { id: String(msgId) });
    },
    setEmojiStatus: function(customEmojiId, params, cb) {
      if (typeof cb === 'function') callbackRegistry['emoji_set'] = cb;
      postEvent('web_app_set_emoji_status', { custom_emoji_id: String(customEmojiId), duration: params && params.duration });
    },
    requestEmojiStatusAccess: function(cb) {
      if (typeof cb === 'function') callbackRegistry['emoji_req'] = cb;
      postEvent('web_app_request_emoji_status_access', {});
    },
    downloadFile: function(params, cb) {
      if (typeof cb === 'function') callbackRegistry['download'] = cb;
      postEvent('web_app_request_file_download', { url: params && params.url, file_name: params && params.file_name });
    },
    showPopup: function(params, cb) {
      if (typeof cb === 'function') callbackRegistry['popup'] = cb;
      postEvent('web_app_open_popup', params || {});
    },
    showAlert: function(message, cb) {
      WebApp.showPopup({ message: String(message || ''), buttons: [{ id: 'ok', type: 'ok' }] }, function() { if (typeof cb === 'function') cb(); });
    },
    showConfirm: function(message, cb) {
      WebApp.showPopup({
        message: String(message || ''),
        buttons: [{ id: 'ok', type: 'ok' }, { id: 'cancel', type: 'cancel' }]
      }, function(btnId) { if (typeof cb === 'function') cb(btnId === 'ok'); });
    },
    showScanQrPopup: function(params, cb) {
      if (typeof cb === 'function') callbackRegistry['qr'] = cb;
      postEvent('web_app_open_scan_qr_popup', params || {});
    },
    closeScanQrPopup: function() { postEvent('web_app_close_scan_qr_popup', {}); },
    readTextFromClipboard: function(cb) {
      var reqId = makeStorageReqId('clip');
      if (typeof cb === 'function') callbackRegistry[reqId] = cb;
      postEvent('web_app_read_text_from_clipboard', { req_id: reqId });
    },
    requestWriteAccess: function(cb) {
      if (typeof cb === 'function') callbackRegistry['write_access'] = cb;
      postEvent('web_app_request_write_access', {});
    },
    requestContact: function(cb) {
      if (typeof cb === 'function') callbackRegistry['contact'] = cb;
      postEvent('web_app_request_phone', {});
    },
    requestOpenIdToken: function(params, cb) {
      if (typeof params === 'function') { cb = params; params = {}; }
      var opts = params || {};
      var reqId = makeStorageReqId('oidc');
      if (typeof cb === 'function') callbackRegistry[reqId] = cb;
      postEvent('web_app_request_oidc_auth', {
        req_id: reqId,
        scope: String(opts.scope || 'openid profile'),
        nonce: String(opts.nonce || ''),
        state: String(opts.state || ''),
        redirect_uri: String(opts.redirect_uri || ''),
        origin: window.location ? String(window.location.origin || '') : '',
        request_access: Boolean(opts.request_access)
      });
    },
    ready: function() { postEvent('web_app_ready', {}); },
    expand: function() { WebApp.isExpanded = true; postEvent('web_app_expand', {}); },
    close: function() { postEvent('web_app_close', {}); }
  };

  var Login = {
    auth: function(options, cb) {
      if (typeof options === 'function') { cb = options; options = {}; }
      var opts = options || {};
      var scope = opts.request_access ? 'openid profile phone' : (opts.scope || 'openid profile');
      WebApp.requestOpenIdToken({
        scope: scope,
        nonce: opts.nonce || '',
        state: opts.state || '',
        redirect_uri: opts.redirect_uri || '',
        request_access: Boolean(opts.request_access)
      }, function(ok, res) {
        if (typeof cb === 'function') {
          if (ok && res) {
            var authResult = Object.assign({}, res.user || {}, {
              id_token: res.id_token,
              client_id: res.client_id,
              signing_algorithm: res.signing_algorithm,
              issuer: res.issuer,
              state: res.state,
              nonce: res.nonce,
              auth_date: res.auth_date,
              hash: res.hash
            });
            cb(authResult);
          } else {
            cb(false);
          }
        }
      });
    }
  };

  var WebView = {
    postEvent: postEvent,
    receiveEvent: function(eventType, eventData) {
      var data = eventData || {};
      switch (eventType) {
        case 'themeChanged':
          if (data.theme_params) { WebApp.themeParams = data.theme_params; }
          if (data.color_scheme) { WebApp.colorScheme = data.color_scheme; }
          applyThemeCss(WebApp.themeParams, WebApp.colorScheme);
          break;
        case 'viewportChanged':
          if (typeof data.height === 'number') WebApp.viewportHeight = data.height;
          if (data.is_state_stable) WebApp.viewportStableHeight = WebApp.viewportHeight;
          if (typeof data.is_expanded === 'boolean') WebApp.isExpanded = data.is_expanded;
          applyLayoutCss(WebApp.viewportHeight, WebApp.safeAreaInset, WebApp.contentSafeAreaInset);
          break;
        case 'safeAreaChanged':
          WebApp.safeAreaInset = data;
          applyLayoutCss(WebApp.viewportHeight, WebApp.safeAreaInset, WebApp.contentSafeAreaInset);
          break;
        case 'contentSafeAreaChanged':
          WebApp.contentSafeAreaInset = data;
          applyLayoutCss(WebApp.viewportHeight, WebApp.safeAreaInset, WebApp.contentSafeAreaInset);
          break;
        case 'fullscreenChanged':
          WebApp.isFullscreen = Boolean(data.is_fullscreen);
          break;
        case 'activated':
          WebApp.isActive = true;
          break;
        case 'deactivated':
          WebApp.isActive = false;
          break;
        case 'popupClosed':
          var pcb = callbackRegistry['popup'];
          delete callbackRegistry['popup'];
          if (pcb) pcb(data.button_id || null);
          break;
        case 'qrTextReceived':
          var qcb = callbackRegistry['qr'];
          if (qcb && qcb(data.data || '') === true) {
            delete callbackRegistry['qr'];
            WebApp.closeScanQrPopup();
          }
          break;
        case 'scanQrPopupClosed':
          delete callbackRegistry['qr'];
          break;
        case 'clipboardTextReceived':
          var ccb = callbackRegistry[data.req_id];
          delete callbackRegistry[data.req_id];
          if (ccb) ccb(data.data || '');
          break;
        case 'customMethodInvoked':
          var scb = callbackRegistry[data.req_id];
          delete callbackRegistry[data.req_id];
          if (scb) scb(data.error || null, data.result !== undefined ? data.result : null);
          break;
        case 'writeAccessRequested':
          var wcb = callbackRegistry['write_access'];
          delete callbackRegistry['write_access'];
          if (wcb) wcb(data.status === 'allowed');
          break;
        case 'contactRequested':
          var cncb = callbackRegistry['contact'];
          delete callbackRegistry['contact'];
          if (cncb) cncb(data.status === 'sent', data);
          break;
        case 'invoiceClosed':
          var icb = callbackRegistry['invoice'];
          delete callbackRegistry['invoice'];
          if (icb) icb(data.status || 'cancelled');
          break;
        case 'homeScreenChecked':
          var hcb = callbackRegistry['home_status'];
          delete callbackRegistry['home_status'];
          if (hcb) hcb(data.status || 'unknown');
          break;
        case 'fileDownloadRequested':
          var dcb = callbackRegistry['download'];
          delete callbackRegistry['download'];
          if (dcb) dcb(data.status === 'downloading');
          break;
        case 'emojiStatusSet':
        case 'emojiStatusFailed':
          var ecb = callbackRegistry['emoji_set'];
          delete callbackRegistry['emoji_set'];
          if (ecb) ecb(eventType === 'emojiStatusSet');
          break;
        case 'emojiStatusAccessRequested':
          var ercb = callbackRegistry['emoji_req'];
          delete callbackRegistry['emoji_req'];
          if (ercb) ercb(data.status === 'allowed');
          break;
        case 'biometricManagerUpdated':
          BiometricManager.isInited = true;
          BiometricManager.isBiometricAvailable = Boolean(data.available);
          BiometricManager.biometricType = data.type || 'unknown';
          BiometricManager.isAccessRequested = Boolean(data.access_requested);
          BiometricManager.isAccessGranted = Boolean(data.access_granted);
          BiometricManager.isBiometricTokenSaved = Boolean(data.token_saved);
          BiometricManager.deviceId = data.device_id || '';
          var bicb = callbackRegistry['bio_init']; delete callbackRegistry['bio_init']; if (bicb) bicb();
          var brcb = callbackRegistry['bio_req']; delete callbackRegistry['bio_req']; if (brcb) brcb(BiometricManager.isAccessGranted);
          break;
        case 'biometricAuthRequested':
          var bacb = callbackRegistry['bio_auth']; delete callbackRegistry['bio_auth'];
          if (bacb) bacb(data.status === 'authorized', data.token || '');
          break;
        case 'biometricTokenUpdated':
          var btcb = callbackRegistry['bio_token']; delete callbackRegistry['bio_token'];
          if (btcb) btcb(Boolean(data.isUpdated));
          break;
        case 'accelerometerStarted':
          Accelerometer.isStarted = true;
          var ascb = callbackRegistry['acc_start']; delete callbackRegistry['acc_start']; if (ascb) ascb(true);
          break;
        case 'accelerometerStopped':
          Accelerometer.isStarted = false;
          var axcb = callbackRegistry['acc_stop']; delete callbackRegistry['acc_stop']; if (axcb) axcb(true);
          break;
        case 'accelerometerFailed':
          Accelerometer.isStarted = false;
          var afcb = callbackRegistry['acc_start']; delete callbackRegistry['acc_start']; if (afcb) afcb(false);
          break;
        case 'accelerometerChanged':
          Accelerometer.x = data.x || 0; Accelerometer.y = data.y || 0; Accelerometer.z = data.z || 0;
          break;
        case 'gyroscopeStarted':
          Gyroscope.isStarted = true;
          var gscb = callbackRegistry['gyro_start']; delete callbackRegistry['gyro_start']; if (gscb) gscb(true);
          break;
        case 'gyroscopeStopped':
          Gyroscope.isStarted = false;
          var gxcb = callbackRegistry['gyro_stop']; delete callbackRegistry['gyro_stop']; if (gxcb) gxcb(true);
          break;
        case 'gyroscopeFailed':
          Gyroscope.isStarted = false;
          var gfcb = callbackRegistry['gyro_start']; delete callbackRegistry['gyro_start']; if (gfcb) gfcb(false);
          break;
        case 'gyroscopeChanged':
          Gyroscope.x = data.x || 0; Gyroscope.y = data.y || 0; Gyroscope.z = data.z || 0;
          break;
        case 'deviceOrientationStarted':
          DeviceOrientation.isStarted = true;
          var oscb = callbackRegistry['ori_start']; delete callbackRegistry['ori_start']; if (oscb) oscb(true);
          break;
        case 'deviceOrientationStopped':
          DeviceOrientation.isStarted = false;
          var oxcb = callbackRegistry['ori_stop']; delete callbackRegistry['ori_stop']; if (oxcb) oxcb(true);
          break;
        case 'deviceOrientationFailed':
          DeviceOrientation.isStarted = false;
          var ofcb = callbackRegistry['ori_start']; delete callbackRegistry['ori_start']; if (ofcb) ofcb(false);
          break;
        case 'deviceOrientationChanged':
          DeviceOrientation.absolute = Boolean(data.absolute);
          DeviceOrientation.alpha = data.alpha || 0; DeviceOrientation.beta = data.beta || 0; DeviceOrientation.gamma = data.gamma || 0;
          break;
        case 'locationManagerUpdated':
          LocationManager.isInited = true;
          LocationManager.isLocationAvailable = Boolean(data.available);
          LocationManager.isAccessRequested = Boolean(data.access_requested);
          LocationManager.isAccessGranted = Boolean(data.access_granted);
          var licb = callbackRegistry['loc_init']; delete callbackRegistry['loc_init']; if (licb) licb();
          break;
        case 'locationRequested':
          var lgcb = callbackRegistry['loc_get']; delete callbackRegistry['loc_get'];
          if (lgcb) lgcb(data.available ? data : null);
          break;
        case 'oidcAuthCompleted':
          var ocb = callbackRegistry[data.req_id];
          delete callbackRegistry[data.req_id];
          if (ocb) ocb(Boolean(data.ok), data);
          break;
      }
      emitLocalEvent(eventType, data);
    }
  };

  var telegram = window.Telegram || (window.Telegram = {});
  var kuotex = window.KuoteX || (window.KuoteX = {});
  if (!telegram.WebApp) telegram.WebApp = WebApp;
  if (!telegram.WebView) telegram.WebView = WebView;
  if (!telegram.Login) telegram.Login = Login;
  if (!kuotex.WebApp) kuotex.WebApp = WebApp;
  if (!kuotex.WebView) kuotex.WebView = WebView;
  if (!kuotex.Login) kuotex.Login = Login;
  if (!window.TelegramWebviewProxy) window.TelegramWebviewProxy = { postEvent: postSerializedEvent };
  if (!window.Android) {
    window.Android = {
      postEvent: postSerializedEvent,
      closeWebApp: function() { postEvent('web_app_close', {}); },
      sendData: function(data) { postEvent('web_app_data_send', {data: String(data)}); },
      showAlert: function(message) { WebApp.showAlert(String(message)); },
      openLink: function(url) { postEvent('web_app_open_link', {url: String(url)}); },
      openInvoice: function(url) { postEvent('web_app_open_invoice', {url: String(url)}); }
    };
  }
  if ($isGame) {
    window.TelegramGameProxy = {
      get gameContext() { return gameContext; },
      get initParams() { return getGameInitParams(); },
      shareScore: shareGameScore,
      setGameScore: setGameScore,
      receiveEvent: receiveGameEvent,
      onEvent: function(type, fn) {
        var handlers = gameHandlers[type] || (gameHandlers[type] = []);
        if (typeof fn === 'function' && handlers.indexOf(fn) < 0) handlers.push(fn);
      },
      offEvent: function(type, fn) {
        var handlers = gameHandlers[type];
        if (handlers) gameHandlers[type] = handlers.filter(function(handler) { return handler !== fn; });
      }
    };
    window.TelegramGameProxy_receiveEvent = receiveGameEvent;
  }
  window.__kuotexTelegramWebAppInitialized = {setInitData: setInitData, connect: connectToNative};
  window.addEventListener('message', attachFallbackPort);
  window.addEventListener('pagehide', function() {
    bridgeReady = false;
    if (fallbackPort) fallbackPort.close();
    fallbackPort = null;
  });
  connectToNative();
  function applyCurrentCss() {
    applyThemeCss(WebApp.themeParams, WebApp.colorScheme);
    applyLayoutCss(WebApp.viewportHeight, WebApp.safeAreaInset, WebApp.contentSafeAreaInset);
  }
  if (document.documentElement) applyCurrentCss();
  else document.addEventListener('DOMContentLoaded', applyCurrentCss, { once: true });
})();
        """.trimIndent()
    }
}
