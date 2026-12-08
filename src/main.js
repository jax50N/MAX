import {
  checkAllAllowances,
  requestMicrophoneAllowance,
  requestPhoneAllowance,
  openOverlaySettings,
  openBatterySettings,
  makePhoneCall,
  openWhatsAppChat,
  launchDeviceApp,
  adjustDeviceSetting
} from './bridge.js';
import { parsePhoneCommand } from './intentParser.js';
import { MaxWakeEngine } from './wakeEngine.js';

const STORAGE_KEY = 'max_assistant_settings_v1';

const DEFAULT_APP_MAP = {
  whatsapp: 'com.whatsapp',
  youtube: 'com.google.android.youtube',
  camera: 'com.android.camera2',
  settings: 'com.android.settings',
  chrome: 'com.android.chrome',
  maps: 'com.google.android.apps.maps',
  spotify: 'com.spotify.music',
  instagram: 'com.instagram.android'
};

const DEFAULT_SETTINGS = {
  wakeWord: 'max',
  countryCode: '91',
  ttsEnabled: true,
  alwaysWake: true,
  appMap: DEFAULT_APP_MAP
};

function loadSettings() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return { ...DEFAULT_SETTINGS, appMap: { ...DEFAULT_APP_MAP } };
    const parsed = JSON.parse(raw);
    return {
      wakeWord: parsed.wakeWord || DEFAULT_SETTINGS.wakeWord,
      countryCode: parsed.countryCode || DEFAULT_SETTINGS.countryCode,
      ttsEnabled: parsed.ttsEnabled !== false,
      alwaysWake: parsed.alwaysWake !== false,
      appMap: { ...DEFAULT_APP_MAP, ...(parsed.appMap || {}) }
    };
  } catch {
    return { ...DEFAULT_SETTINGS, appMap: { ...DEFAULT_APP_MAP } };
  }
}

function saveSettings(next) {
  localStorage.setItem(STORAGE_KEY, JSON.stringify(next));
}

let settings = loadSettings();

const dom = {
  wakeWordLabel: document.getElementById('wake-word-label'),
  statusBanner: document.getElementById('status-banner'),
  statusDot: document.getElementById('status-dot'),
  statusText: document.getElementById('status-text'),
  orbWrapper: document.querySelector('.orb-wrapper'),
  orb: document.getElementById('max-orb'),
  orbLabel: document.getElementById('orb-label'),
  liveTranscript: document.getElementById('live-transcript'),
  actionBadge: document.getElementById('action-badge'),
  actionDetail: document.getElementById('action-detail'),
  manualInput: document.getElementById('manual-command-input'),
  btnRunCommand: document.getElementById('btn-run-command'),
  btnClearLog: document.getElementById('btn-clear-log'),
  btnQuickCall: document.getElementById('btn-quick-call'),
  btnQuickWa: document.getElementById('btn-quick-wa'),
  btnQuickApp: document.getElementById('btn-quick-app'),
  btnQuickToggleWake: document.getElementById('btn-quick-toggle-wake'),
  wakeToggleTitle: document.getElementById('wake-toggle-title'),
  wakeToggleDesc: document.getElementById('wake-toggle-desc'),

  allowancesModal: document.getElementById('allowances-modal'),
  settingsModal: document.getElementById('settings-modal'),
  btnPermissions: document.getElementById('btn-permissions'),
  btnCloseAllowances: document.getElementById('btn-close-allowances'),
  btnRefreshAllowances: document.getElementById('btn-refresh-allowances'),
  btnGrantAll: document.getElementById('btn-grant-all'),
  btnGrantMic: document.getElementById('btn-grant-mic'),
  btnGrantPhone: document.getElementById('btn-grant-phone'),
  btnGrantOverlay: document.getElementById('btn-grant-overlay'),
  btnGrantBattery: document.getElementById('btn-grant-battery'),
  btnTestApps: document.getElementById('btn-test-apps'),

  badgePermMic: document.getElementById('badge-perm-mic'),
  badgePermPhone: document.getElementById('badge-perm-phone'),
  badgePermOverlay: document.getElementById('badge-perm-overlay'),
  badgePermBattery: document.getElementById('badge-perm-battery'),

  btnSettings: document.getElementById('btn-settings'),
  btnCloseSettings: document.getElementById('btn-close-settings'),
  btnSaveSettings: document.getElementById('btn-save-settings'),
  btnResetSettings: document.getElementById('btn-reset-settings'),
  settingWakeWord: document.getElementById('setting-wake-word'),
  settingCountryCode: document.getElementById('setting-country-code'),
  settingTts: document.getElementById('setting-tts'),
  settingAlwaysWake: document.getElementById('setting-always-wake'),
  settingAppMap: document.getElementById('setting-app-map')
};

function speak(text) {
  if (!settings.ttsEnabled || !('speechSynthesis' in window) || !text) return;
  try {
    window.speechSynthesis.cancel();
    const utter = new SpeechSynthesisUtterance(text);
    utter.rate = 1.05;
    window.speechSynthesis.speak(utter);
  } catch {
    // ignore TTS errors
  }
}

function setActionStatus(label, detail, tone = 'idle') {
  dom.actionBadge.textContent = label.toUpperCase();
  dom.actionBadge.className = 'badge';
  if (tone === 'ok') dom.actionBadge.classList.add('badge-ok');
  else if (tone === 'warn') dom.actionBadge.classList.add('badge-warn');
  else dom.actionBadge.classList.add('badge-idle');
  dom.actionDetail.textContent = detail;
}

function setOrbMode(mode) {
  const displayWake = settings.wakeWord.toUpperCase();
  dom.wakeWordLabel.textContent = displayWake;
  dom.orb.classList.remove('state-standby', 'state-wake-listening', 'state-command-active', 'state-paused');
  dom.orbWrapper.classList.remove('wake-active');

  if (mode === 'command') {
    dom.orb.classList.add('state-command-active');
    dom.orbLabel.textContent = 'SPEAK NOW';
    dom.statusText.textContent = `Wake word "${displayWake}" detected — listening for command...`;
    dom.statusDot.style.background = '#34d399';
    dom.wakeToggleTitle.textContent = 'Wake: Active';
    dom.wakeToggleDesc.textContent = 'Capturing command now';
  } else if (mode === 'wake') {
    dom.orb.classList.add('state-wake-listening');
    dom.orbWrapper.classList.add('wake-active');
    dom.orbLabel.textContent = `SAY "${displayWake}"`;
    dom.statusText.textContent = `Hands-free active — say "${displayWake}" anytime`;
    dom.statusDot.style.background = '#38bdf8';
    dom.wakeToggleTitle.textContent = 'Wake: Active';
    dom.wakeToggleDesc.textContent = `Tap to pause "${displayWake}"`;
  } else {
    dom.orb.classList.add('state-paused');
    dom.orbLabel.textContent = 'PAUSED';
    dom.statusText.textContent = `Wake word "${displayWake}" is paused`;
    dom.statusDot.style.background = '#fbbf24';
    dom.wakeToggleTitle.textContent = 'Wake: Paused';
    dom.wakeToggleDesc.textContent = `Tap to resume "${displayWake}"`;
  }
}

const wakeEngine = new MaxWakeEngine({
  wakeWord: settings.wakeWord,
  onWakeDetected: () => {
    setOrbMode('command');
    speak('Yes?');
  },
  onPartialTranscript: (transcript) => {
    dom.liveTranscript.textContent = transcript;
  },
  onCommandCaptured: async (commandText) => {
    await executeCommandText(commandText);
    setOrbMode(settings.alwaysWake ? 'wake' : 'paused');
  },
  onStateChange: (mode) => {
    setOrbMode(mode);
  },
  onError: (err) => {
    setActionStatus('MIC NOTICE', `Speech listener notice: ${err}`, 'warn');
  }
});

async function executeCommandText(commandText) {
  const parsed = parsePhoneCommand(commandText);
  dom.liveTranscript.textContent = commandText;

  try {
    if (parsed.type === 'wake_ack') {
      setActionStatus('LISTENING', 'MAX is ready. Say a command like "call 9876543210" or "open whatsapp".', 'ok');
      speak('MAX is ready.');
      return;
    }

    if (parsed.type === 'call') {
      const res = await makePhoneCall(parsed.phoneNumber, settings.countryCode);
      setActionStatus('CALLING', `Calling ${res.target || parsed.phoneNumber}`, 'ok');
      speak(`Calling ${parsed.phoneNumber}`);
      return;
    }

    if (parsed.type === 'whatsapp') {
      const res = await openWhatsAppChat(parsed.phone, parsed.message, settings.countryCode);
      const label = parsed.phone ? `Opening WhatsApp chat with ${parsed.phone}` : 'Opening WhatsApp';
      setActionStatus('WHATSAPP', label, 'ok');
      speak(label);
      return;
    }

    if (parsed.type === 'open_app') {
      const res = await launchDeviceApp(parsed.appName, settings.appMap);
      setActionStatus('APP LAUNCH', `Opening ${parsed.appName} (${res.packageName || 'intent'})`, 'ok');
      speak(`Opening ${parsed.appName}`);
      return;
    }

    if (parsed.type === 'device_setting') {
      await adjustDeviceSetting(parsed.setting);
      setActionStatus('DEVICE CTRL', `Executed device setting action: ${parsed.setting}`, 'ok');
      speak(`Adjusting ${parsed.setting.replace('_', ' ')}`);
      return;
    }

    setActionStatus('UNRECOGNIZED', `Heard "${commandText}". Try "call [number]", "whatsapp [number]", or "open [app]".`, 'warn');
  } catch (err) {
    setActionStatus('ACTION FAILED', err?.message || 'Unable to run phone command.', 'warn');
  }
}

function applyPermBadge(el, status) {
  el.className = 'perm-pill';
  const normalized = String(status || 'unknown').toLowerCase();
  if (normalized === 'granted' || normalized === 'ready' || normalized === 'ignoring') {
    el.textContent = 'GRANTED';
    el.classList.add('perm-ready');
  } else if (normalized === 'denied') {
    el.textContent = 'DENIED';
    el.classList.add('perm-denied');
  } else {
    el.textContent = normalized.toUpperCase();
    el.classList.add('perm-pending');
  }
}

async function refreshAllowancesUI() {
  const status = await checkAllAllowances();
  applyPermBadge(dom.badgePermMic, status.microphone);
  applyPermBadge(dom.badgePermPhone, status.phone);
  applyPermBadge(dom.badgePermOverlay, status.overlay);
  applyPermBadge(dom.badgePermBattery, status.battery);
}

dom.orb.addEventListener('click', () => {
  wakeEngine.triggerCommandWindowNow();
});

dom.btnQuickToggleWake.addEventListener('click', () => {
  wakeEngine.toggle();
});

dom.btnQuickCall.addEventListener('click', () => {
  const num = prompt('Enter phone number to call:');
  if (num) executeCommandText(`call ${num}`);
});

dom.btnQuickWa.addEventListener('click', () => {
  const phone = prompt('Enter WhatsApp number (with or without country code):');
  if (phone !== null) {
    executeCommandText(phone.trim() ? `open whatsapp ${phone.trim()}` : 'open whatsapp');
  }
});

dom.btnQuickApp.addEventListener('click', () => {
  const app = prompt('Enter app name or package (e.g. youtube, camera, settings):');
  if (app && app.trim()) {
    executeCommandText(`open ${app.trim()}`);
  }
});

dom.btnRunCommand.addEventListener('click', () => {
  const val = dom.manualInput.value.trim();
  if (!val) return;
  executeCommandText(val);
  dom.manualInput.value = '';
});

dom.manualInput.addEventListener('keydown', (e) => {
  if (e.key === 'Enter') {
    e.preventDefault();
    dom.btnRunCommand.click();
  }
});

dom.btnClearLog.addEventListener('click', () => {
  dom.liveTranscript.textContent = `Listening for wake word "${settings.wakeWord.toUpperCase()}"...`;
  setActionStatus('IDLE', 'No phone action executed yet.', 'idle');
});

dom.btnPermissions.addEventListener('click', async () => {
  dom.allowancesModal.classList.remove('hidden');
  await refreshAllowancesUI();
});

dom.btnCloseAllowances.addEventListener('click', () => {
  dom.allowancesModal.classList.add('hidden');
});

dom.btnRefreshAllowances.addEventListener('click', refreshAllowancesUI);

dom.btnGrantMic.addEventListener('click', async () => {
  await requestMicrophoneAllowance();
  await refreshAllowancesUI();
  wakeEngine.start();
});

dom.btnGrantPhone.addEventListener('click', async () => {
  await requestPhoneAllowance();
  await refreshAllowancesUI();
});

dom.btnGrantOverlay.addEventListener('click', async () => {
  await openOverlaySettings();
  await refreshAllowancesUI();
});

dom.btnGrantBattery.addEventListener('click', async () => {
  await openBatterySettings();
  await refreshAllowancesUI();
});

dom.btnTestApps.addEventListener('click', async () => {
  try {
    await launchDeviceApp('settings', settings.appMap);
    setActionStatus('APP TEST', 'Launched Settings intent.', 'ok');
  } catch (err) {
    setActionStatus('APP TEST FAILED', err.message, 'warn');
  }
});

dom.btnGrantAll.addEventListener('click', async () => {
  await requestMicrophoneAllowance();
  await requestPhoneAllowance();
  await refreshAllowancesUI();
});

dom.btnSettings.addEventListener('click', () => {
  dom.settingWakeWord.value = settings.wakeWord;
  dom.settingCountryCode.value = settings.countryCode;
  dom.settingTts.checked = settings.ttsEnabled;
  dom.settingAlwaysWake.checked = settings.alwaysWake;
  dom.settingAppMap.value = JSON.stringify(settings.appMap, null, 2);
  dom.settingsModal.classList.remove('hidden');
});

dom.btnCloseSettings.addEventListener('click', () => {
  dom.settingsModal.classList.add('hidden');
});

dom.btnSaveSettings.addEventListener('click', () => {
  let parsedMap = { ...DEFAULT_APP_MAP };
  try {
    parsedMap = JSON.parse(dom.settingAppMap.value);
  } catch {
    setActionStatus('INVALID JSON', 'App map JSON was invalid; kept previous map.', 'warn');
    return;
  }

  settings = {
    wakeWord: (dom.settingWakeWord.value || 'max').trim().toLowerCase(),
    countryCode: (dom.settingCountryCode.value || '91').replace(/[^\d]/g, '') || '91',
    ttsEnabled: Boolean(dom.settingTts.checked),
    alwaysWake: Boolean(dom.settingAlwaysWake.checked),
    appMap: parsedMap
  };

  saveSettings(settings);
  wakeEngine.setWakeWord(settings.wakeWord);
  wakeEngine.setAlwaysWake(settings.alwaysWake);
  setOrbMode(settings.alwaysWake ? 'wake' : 'paused');
  dom.settingsModal.classList.add('hidden');
  setActionStatus('SAVED', `Wake word set to "${settings.wakeWord.toUpperCase()}".`, 'ok');
});

dom.btnResetSettings.addEventListener('click', () => {
  settings = { ...DEFAULT_SETTINGS, appMap: { ...DEFAULT_APP_MAP } };
  saveSettings(settings);
  dom.settingWakeWord.value = settings.wakeWord;
  dom.settingCountryCode.value = settings.countryCode;
  dom.settingTts.checked = settings.ttsEnabled;
  dom.settingAlwaysWake.checked = settings.alwaysWake;
  dom.settingAppMap.value = JSON.stringify(settings.appMap, null, 2);
  wakeEngine.setWakeWord(settings.wakeWord);
  wakeEngine.setAlwaysWake(settings.alwaysWake);
  setOrbMode(settings.alwaysWake ? 'wake' : 'paused');
});

(async function boot() {
  setOrbMode(settings.alwaysWake ? 'wake' : 'paused');
  await refreshAllowancesUI();
  if (settings.alwaysWake) {
    wakeEngine.start();
  }
})();
