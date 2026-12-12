export type Action = { type: 'open_app'; app: 'spotify' | 'maps' | 'youtube' } | { type: 'open_settings' } | { type: 'unsupported'; feature: string };
export type Reply = { speech: string; display: string; action?: Action; needsConfirmation?: boolean };

export async function respond(transcript: string): Promise<Reply> {
  const text = transcript.trim().toLowerCase();
  if (!text) return { speech: 'I didn’t quite catch that. Would you say it again, please?', display: 'I didn’t catch that.' };
  if (/\b(open|launch)\b.*\bspotify\b/.test(text)) return { speech: 'Certainly. Shall I open Spotify?', display: 'Open Spotify?', action: { type: 'open_app', app: 'spotify' }, needsConfirmation: true };
  if (/\b(open|launch)\b.*\b(youtube|you tube)\b/.test(text)) return { speech: 'Certainly. Shall I open YouTube?', display: 'Open YouTube?', action: { type: 'open_app', app: 'youtube' }, needsConfirmation: true };
  if (/\b(open|launch)\b.*\b(maps|google maps)\b/.test(text)) return { speech: 'Certainly. Shall I open Maps?', display: 'Open Maps?', action: { type: 'open_app', app: 'maps' }, needsConfirmation: true };
  if (/\b(settings|permissions|privacy)\b/.test(text)) return { speech: 'I can open the system settings for you. Shall I?', display: 'Open system settings?', action: { type: 'open_settings' }, needsConfirmation: true };
  if (/\b(call|phone|text|message|remind|reminder)\b/.test(text)) return { speech: 'I can’t complete that yet. Calls, messages and reminders need a secure, platform-specific setup. I can help with app launching or system settings for now.', display: 'That capability is not connected yet.' };
  return { speech: 'I’m afraid my assistant service is still in its demonstration mode. I can open a few apps or system settings. What would you like me to do?', display: 'Demo mode · try “Open Spotify”.' };
}

export function validateReply(value: Reply): boolean {
  if (!value || typeof value.speech !== 'string' || typeof value.display !== 'string') return false;
  if (!value.action) return true;
  if (value.action.type === 'open_app') return ['spotify', 'maps', 'youtube'].includes(value.action.app) && value.needsConfirmation === true;
  return value.action.type === 'open_settings' ? value.needsConfirmation === true : value.action.type === 'unsupported';
}
