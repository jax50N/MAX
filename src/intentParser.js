export function extractCommandAfterWakeWord(transcript, wakeWord = 'max') {
  const clean = String(transcript || '').trim();
  if (!clean) return { matchedWakeWord: false, commandText: '' };

  const escaped = wakeWord.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const regex = new RegExp(`\b${escaped}\b[,:\s-]*`, 'i');
  const match = clean.match(regex);

  if (!match) {
    return { matchedWakeWord: false, commandText: clean };
  }

  const idx = match.index + match[0].length;
  const remainder = clean.slice(idx).trim();
  return { matchedWakeWord: true, commandText: remainder };
}

export function parsePhoneCommand(rawCommand) {
  const text = String(rawCommand || '').trim();
  const lower = text.toLowerCase();

  if (!lower) {
    return { type: 'wake_ack', raw: text };
  }

  const callMatch = lower.match(/^(?:call|dial|phone|ring)\s+([+\d\s-]{6,20})$/i);
  if (callMatch) {
    return {
      type: 'call',
      phoneNumber: callMatch[1].replace(/[^+\d]/g, ''),
      raw: text
    };
  }

  const waWithMsg = text.match(
    /(?:whatsapp|wa)(?:\s+chat)?\s+([+\d\s-]{7,20})\s+(?:saying|message|text)?\s*(.+)$/i
  );
  if (waWithMsg) {
    return {
      type: 'whatsapp',
      phone: waWithMsg[1].replace(/[^\d]/g, ''),
      message: waWithMsg[2].trim(),
      raw: text
    };
  }

  const msgOnWa = text.match(
    /(?:message|text|chat)\s+([+\d\s-]{7,20})\s+(?:on|in|via)\s+(?:whatsapp|wa)(?:\s+(.+))?$/i
  );
  if (msgOnWa) {
    return {
      type: 'whatsapp',
      phone: msgOnWa[1].replace(/[^\d]/g, ''),
      message: (msgOnWa[2] || '').trim(),
      raw: text
    };
  }

  const waOpenPhone = lower.match(/^(?:open\s+)?(?:whatsapp|wa)(?:\s+chat)?\s+([+\d\s-]{7,20})$/i);
  if (waOpenPhone) {
    return {
      type: 'whatsapp',
      phone: waOpenPhone[1].replace(/[^\d]/g, ''),
      message: '',
      raw: text
    };
  }

  const openAppMatch = lower.match(/^(?:open|launch|start)\s+(.+)$/i);
  if (openAppMatch) {
    const target = openAppMatch[1].trim();
    if (target === 'whatsapp' || target === 'wa') {
      return { type: 'whatsapp', phone: '', message: '', raw: text };
    }
    return {
      type: 'open_app',
      appName: target,
      raw: text
    };
  }

  if (/\b(wifi|wi-fi)\b/i.test(lower)) {
    return { type: 'device_setting', setting: 'wifi', raw: text };
  }
  if (/\bbluetooth\b/i.test(lower)) {
    return { type: 'device_setting', setting: 'bluetooth', raw: text };
  }
  if (/\b(volume up|louder)\b/i.test(lower)) {
    return { type: 'device_setting', setting: 'volume_up', raw: text };
  }
  if (/\b(volume down|quieter|lower volume)\b/i.test(lower)) {
    return { type: 'device_setting', setting: 'volume_down', raw: text };
  }
  if (/\bmute\b/i.test(lower)) {
    return { type: 'device_setting', setting: 'mute', raw: text };
  }

  return {
    type: 'unknown',
    raw: text
  };
}
