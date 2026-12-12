import { Linking, Platform } from 'react-native';
import type { Action } from '../assistant/mockAssistant';

const schemes: Record<string, string[]> = {
  spotify: ['spotify://', 'https://open.spotify.com'],
  youtube: ['youtube://', 'https://www.youtube.com'],
  maps: Platform.OS === 'ios' ? ['maps://', 'https://maps.apple.com'] : ['googlemaps://', 'geo:0,0?q=maps'],
};

export async function execute(action: Action): Promise<string> {
  if (action.type === 'open_settings') {
    await Linking.openSettings();
    return 'System settings opened.';
  }
  if (action.type !== 'open_app') return 'That action is not available yet.';
  for (const url of schemes[action.app] ?? []) {
    try {
      if (await Linking.canOpenURL(url)) { await Linking.openURL(url); return `${action.app} opened.`; }
    } catch { /* Try the next user-facing fallback. */ }
  }
  return `I couldn’t find ${action.app}. Please choose it from your home screen.`;
}
