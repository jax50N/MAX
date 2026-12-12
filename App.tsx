import React, { useEffect, useRef, useState } from 'react';
import { Animated, Text, TouchableOpacity, View } from 'react-native';
import { StatusBar } from 'expo-status-bar';
import * as Speech from 'expo-speech';
import { ExpoSpeechRecognitionModule, useSpeechRecognitionEvent } from 'expo-speech-recognition';
import { SettingsScreen } from './src/settings/SettingsScreen';
import { respond, validateReply, type Reply } from './src/assistant/mockAssistant';
import { execute } from './src/phone/capabilities';
import { ink, styles } from './src/ui/styles';
import type { Phase, Prefs } from './src/ui/types';

export default function App() {
  const [phase, setPhase] = useState<Phase>('idle');
  const [message, setMessage] = useState('Press the microphone and tell me what you need.');
  const [heard, setHeard] = useState('');
  const [pending, setPending] = useState<Reply | null>(null);
  const [settings, setSettings] = useState(false);
  const [prefs, setPrefs] = useState<Prefs>({ voice: true, microphoneEnabled: true, largeText: false, reducedMotion: false, locale: 'en-GB' });
  const pulse = useRef(new Animated.Value(1)).current;
  const requestRef = useRef(0);
  const size = prefs.largeText ? 1.14 : 1;
  function speak(text: string): Promise<void> {
    return new Promise((resolve) => Speech.speak(text, { language: prefs.locale, rate: 0.94, onDone: resolve, onError: resolve, onStopped: resolve }));
  }

  useEffect(() => {
    if (prefs.reducedMotion || phase === 'idle' || phase === 'confirm') { pulse.stopAnimation(); pulse.setValue(1); return; }
    const loop = Animated.loop(Animated.sequence([
      Animated.timing(pulse, { toValue: 1.06, duration: 900, useNativeDriver: true }),
      Animated.timing(pulse, { toValue: 1, duration: 900, useNativeDriver: true }),
    ]));
    loop.start();
    return () => loop.stop();
  }, [phase, prefs.reducedMotion, pulse]);

  useSpeechRecognitionEvent('start', () => { setPhase('listening'); setMessage('I’m listening.'); });
  useSpeechRecognitionEvent('result', (event) => {
    const transcript = event.results?.[0]?.transcript?.trim();
    if (transcript && event.isFinal) void handleTranscript(transcript);
  });
  useSpeechRecognitionEvent('error', (event) => {
    requestRef.current++;
    setPhase('idle'); setPending(null);
    const denied = /permission|not authorized/i.test(event.message ?? event.error ?? '');
    setMessage(denied ? 'Microphone or speech access is off. You can enable it in settings.' : 'Speech recognition is unavailable. Please try again or check your connection.');
  });
  useSpeechRecognitionEvent('end', () => {
    setPhase((p) => p === 'listening' ? 'idle' : p);
  });

  async function handleTranscript(transcript: string) {
    const id = ++requestRef.current;
    setHeard(transcript); setPending(null); setPhase('thinking'); setMessage('One moment, please.');
    try {
      const reply = await respond(transcript);
      if (id !== requestRef.current) return;
      if (!validateReply(reply)) throw new Error('Invalid assistant response');
      if (reply.action && reply.needsConfirmation) {
        setPending(reply); setPhase('confirm'); setMessage('Shall I go ahead?');
        if (prefs.voice) { setPhase('speaking'); await speak(reply.speech); setPhase('confirm'); }
      } else {
        setMessage(reply.display); setPhase('speaking');
        if (prefs.voice) await speak(reply.speech);
        if (id === requestRef.current) setPhase('idle');
      }
    } catch {
      setMessage('My assistant service is unavailable. Please try again.'); setPhase('idle');
    }
  }

  async function startListening() {
    if (phase === 'listening') { cancel(); return; }
    if (!prefs.microphoneEnabled) { setMessage('Microphone use is disabled in settings.'); return; }
    setHeard(''); setPending(null); setMessage('Requesting speech access…');
    try {
      const permission = await ExpoSpeechRecognitionModule.requestPermissionsAsync();
      if (!permission.granted) { setMessage('Speech access is off. You can enable it in settings.'); return; }
      ExpoSpeechRecognitionModule.start({ lang: prefs.locale, interimResults: false, continuous: false });
    } catch {
      setMessage('Speech recognition isn’t available on this device.'); setPhase('idle');
    }
  }

  function cancel() {
    requestRef.current++;
    ExpoSpeechRecognitionModule.abort(); Speech.stop(); setPending(null); setPhase('idle'); setMessage('Cancelled. I’m ready when you are.');
  }

  async function confirmAction() {
    if (!pending?.action) return;
    setPhase('thinking'); setPending(null); setMessage('Just a moment…');
    try { setMessage(await execute(pending.action)); }
    catch { setMessage('I couldn’t open that. Please try from your home screen or system settings.'); }
    setPhase('idle');
  }

  function openSettings() { cancel(); setSettings(true); }
  const status = phase === 'listening' ? 'Listening' : phase === 'thinking' ? 'Thinking' : phase === 'speaking' ? 'Speaking' : phase === 'confirm' ? 'Ready to act' : 'At your service';

  if (settings) return <><StatusBar style="light" /><SettingsScreen prefs={prefs} setPrefs={setPrefs} onClose={() => setSettings(false)} /></>;
  return <View style={styles.screen}>
    <StatusBar style="light" />
    <View style={styles.top}>
      <Text style={styles.brand} accessibilityRole="header">MAX</Text>
      <TouchableOpacity style={styles.iconButton} onPress={openSettings} accessibilityRole="button" accessibilityLabel="Settings">
        <Text style={styles.iconText}>⚙</Text>
      </TouchableOpacity>
    </View>
    <View style={styles.center}>
      <View style={styles.orbWrap} accessible accessibilityLabel={`MAX is ${status.toLowerCase()}`}>
        <Animated.View style={[styles.ring, { transform: [{ scale: pulse }] }]} />
        <Animated.View style={[styles.orb, { transform: [{ scale: pulse.interpolate({ inputRange: [1, 1.06], outputRange: [1, 1.025] }) }] }]}>
          <View style={styles.orbCore} />
        </Animated.View>
      </View>
      <Text style={[styles.status, { fontSize: 24 * size }]} accessibilityLiveRegion="polite">{status}</Text>
      <Text style={[styles.detail, { fontSize: 14 * size }]}>{message}</Text>
      {!!heard && <Text style={[styles.heard, { fontSize: 16 * size }]} accessibilityLabel={`I heard: ${heard}`}>“{heard}”</Text>}
      {pending && <View style={styles.card} accessibilityRole="summary">
        <Text style={styles.cardLabel}>PLEASE CONFIRM</Text>
        <Text style={styles.cardText}>{pending.display}</Text>
        <View style={styles.cardActions}>
          <TouchableOpacity style={styles.actionButton} onPress={() => void confirmAction()} accessibilityRole="button"><Text style={styles.actionText}>Go ahead</Text></TouchableOpacity>
          <TouchableOpacity style={styles.cancelAction} onPress={cancel} accessibilityRole="button"><Text style={styles.cancelActionText}>Cancel</Text></TouchableOpacity>
        </View>
      </View>}
    </View>
    <View style={styles.controls}>
      <TouchableOpacity onPress={() => void startListening()} style={[styles.mic, phase === 'listening' && styles.micOff]} accessibilityRole="button" accessibilityLabel={phase === 'listening' ? 'Stop listening' : 'Start voice request'} accessibilityHint="Speech recognition starts only after you press this button.">
        {phase === 'listening' ? <Text style={[styles.micGlyph, { color: ink }]}>■</Text> : <><View style={styles.micBody} /><View style={styles.micArc} /><View style={styles.micStem} /></>}
      </TouchableOpacity>
      <Text style={styles.micLabel}>{phase === 'listening' ? 'TAP TO STOP' : 'TAP TO SPEAK'}</Text>
      {(phase === 'thinking' || phase === 'speaking') && <TouchableOpacity onPress={cancel} accessibilityRole="button"><Text style={styles.cancel}>Cancel</Text></TouchableOpacity>}
    </View>
  </View>;
}
