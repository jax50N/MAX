import React from 'react';
import { ScrollView, Switch, Text, TouchableOpacity, View } from 'react-native';
import { styles } from '../ui/styles';
import type { Prefs } from '../ui/types';

type Props = { prefs: Prefs; setPrefs: (p: Prefs) => void; onClose: () => void };
export function SettingsScreen({ prefs, setPrefs, onClose }: Props) {
  const toggle = (key: 'reducedMotion' | 'largeText' | 'voice' | 'microphoneEnabled') => setPrefs({ ...prefs, [key]: !prefs[key] });
  return <ScrollView style={styles.settings} contentContainerStyle={{ padding: 24, paddingTop: 58 }}>
    <TouchableOpacity onPress={onClose} accessibilityRole="button"><Text style={styles.back}>‹  Back</Text></TouchableOpacity>
    <Text style={styles.kicker}>PREFERENCES</Text><Text style={styles.title}>Settings</Text>
    <Text style={styles.section}>VOICE & LANGUAGE</Text>
    <View style={styles.row}><Text style={styles.rowTitle}>Spoken replies</Text><Switch value={prefs.voice} onValueChange={() => toggle('voice')} accessibilityLabel="Spoken replies" /></View>
    <View style={styles.row}><Text style={styles.rowTitle}>Recognition language</Text><TouchableOpacity onPress={() => setPrefs({ ...prefs, locale: prefs.locale === 'en-GB' ? 'en-US' : 'en-GB' })} accessibilityRole="button" accessibilityLabel={`Language ${prefs.locale === 'en-GB' ? 'English UK' : 'English US'}. Change language`}><Text style={{ color: '#7DE2D0', fontSize: 14 }}>{prefs.locale === 'en-GB' ? 'English (UK)  ›' : 'English (US)  ›'}</Text></TouchableOpacity></View>
    <Text style={styles.hint}>This demo assistant responds in English. Recognition availability depends on the device’s installed speech language support.</Text>
    <Text style={styles.section}>ACCESSIBILITY</Text>
    <View style={styles.row}><Text style={styles.rowTitle}>Larger on-screen text</Text><Switch value={prefs.largeText} onValueChange={() => toggle('largeText')} accessibilityLabel="Larger on-screen text" /></View>
    <View style={styles.row}><Text style={styles.rowTitle}>Reduce animation</Text><Switch value={prefs.reducedMotion} onValueChange={() => toggle('reducedMotion')} accessibilityLabel="Reduce animation" /></View>
    <Text style={styles.section}>PRIVACY & PERMISSIONS</Text>
    <View style={styles.row}><Text style={styles.rowTitle}>Allow MAX to use microphone</Text><Switch value={prefs.microphoneEnabled} onValueChange={() => toggle('microphoneEnabled')} accessibilityLabel="Allow MAX to use microphone" /></View>
    <Text style={styles.hint}>MAX listens only after you press the microphone. This demo stores no transcript and sends no audio or personal data to an AI service. Native speech services may process audio according to your device settings.</Text>
    <Text style={styles.hint}>To change microphone access, open your phone’s system settings.</Text>
    <Text style={styles.section}>CAPABILITIES</Text>
    <Text style={styles.hint}>Installed app discovery, contacts, messaging, calling and device settings control are restricted or require dedicated platform flows. This demo only opens a small allow-list of app links and system settings. Reminders are not yet saved.</Text>
  </ScrollView>;
}
