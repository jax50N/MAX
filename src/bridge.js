import { Capacitor, registerPlugin } from '@capacitor/core';

const MaxDevice = registerPlugin('MaxDevice');

export function isNativeAndroid() {
  return Capacitor.isNativePlatform() && Capacitor.getPlatform() === 'android';
}

export async function checkAllAllowances() {
  if (!isNativeAndroid()) {
    const micSupported = Boolean(window.SpeechRecognition || window.webkitSpeechRecognition);
    return {
      microphone: micSupported ? 'granted' : 'unavailable',
      phone: 'web_unsupported',
      overlay: 'web_unsupported',
      battery: 'web_unsupported',
      apps: 'ready'
    };
  }
  return await MaxDevice.checkAllowances();
}

export async function requestMicrophoneAllowance() {
  if (!isNativeAndroid()) {
    if (navigator.mediaDevices && navigator.mediaDevices.getUserMedia) {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      stream.getTracks().forEach((t) => t.stop());
      return { granted: true };
    }
    return { granted: false };
  }
  return await MaxDevice.requestMicrophonePermission();
}

export async function requestPhoneAllowance() {
  if (!isNativeAndroid()) {
    return { granted: false, reason: 'Requires Android native runtime' };
  }
  return await MaxDevice.requestPhonePermission();
}

export async function openOverlaySettings() {
  if (!isNativeAndroid()) {
    return { opened: false };
  }
  return await MaxDevice.openOverlaySettings();
}

export async function openBatterySettings() {
  if (!isNativeAndroid()) {
    return { opened: false };
  }
  return await MaxDevice.openBatteryOptimizationSettings();
}

export async function makePhoneCall(rawNumber, countryCode = '91') {
  const digits = String(rawNumber || '').replace(/[^\d+]/g, '');
  if (!digits) {
    throw new Error('No valid phone number provided.');
  }
  const normalized = digits.startsWith('+')
    ? digits
    : digits.length === 10
      ? `+${countryCode}${digits}`
      : digits;

  if (!isNativeAndroid()) {
    window.location.href = `tel:${normalized}`;
    return { action: 'call', target: normalized, mode: 'browser_tel' };
  }

  return await MaxDevice.makeCall({ phoneNumber: normalized });
}

export async function openWhatsAppChat(target, message = '', countryCode = '91') {
  const cleanedRaw = String(target || '').trim();
  const digitsOnly = cleanedRaw.replace(/[^\d]/g, '');
  const phone =
    digitsOnly.length === 10 ? `${countryCode}${digitsOnly}` : digitsOnly;

  if (!isNativeAndroid()) {
    const base = phone ? `https://wa.me/${phone}` : 'https://wa.me/';
    const url = message ? `${base}?text=${encodeURIComponent(message)}` : base;
    window.open(url, '_blank', 'noopener,noreferrer');
    return { action: 'whatsapp', target: phone || 'whatsapp', mode: 'web' };
  }

  return await MaxDevice.openWhatsApp({
    phone,
    message
  });
}

export async function launchDeviceApp(appNameOrPackage, customAppMap = {}) {
  const key = String(appNameOrPackage || '').trim().toLowerCase();
  if (!key) {
    throw new Error('No app name specified.');
  }

  const defaultPackages = {
    whatsapp: 'com.whatsapp',
    'whatsapp business': 'com.whatsapp.w4b',
    youtube: 'com.google.android.youtube',
    camera: 'com.android.camera2',
    settings: 'com.android.settings',
    chrome: 'com.android.chrome',
    maps: 'com.google.android.apps.maps',
    spotify: 'com.spotify.music',
    instagram: 'com.instagram.android',
    phone: 'com.android.dialer',
    messages: 'com.google.android.apps.messaging',
    clock: 'com.android.deskclock',
    calculator: 'com.google.android.calculator'
  };

  const mergedMap = { ...defaultPackages, ...customAppMap };
  const resolvedPackage = mergedMap[key] || (key.includes('.') ? key : null);

  if (!isNativeAndroid()) {
    return {
      action: 'open_app',
      appName: key,
      packageName: resolvedPackage || key,
      mode: 'web_preview'
    };
  }

  return await MaxDevice.openApp({
    appName: key,
    packageName: resolvedPackage || ''
  });
}

export async function adjustDeviceSetting(settingName, value = null) {
  if (!isNativeAndroid()) {
    return { action: 'device_setting', setting: settingName, mode: 'web_preview' };
  }
  return await MaxDevice.deviceControl({ setting: settingName, value });
}
