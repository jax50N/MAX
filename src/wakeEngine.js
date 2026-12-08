import { extractCommandAfterWakeWord } from './intentParser.js';

export class MaxWakeEngine {
  constructor({
    wakeWord = 'max',
    onWakeDetected = () => {},
    onCommandCaptured = () => {},
    onPartialTranscript = () => {},
    onStateChange = () => {},
    onError = () => {}
  }) {
    this.wakeWord = wakeWord;
    this.onWakeDetected = onWakeDetected;
    this.onCommandCaptured = onCommandCaptured;
    this.onPartialTranscript = onPartialTranscript;
    this.onStateChange = onStateChange;
    this.onError = onError;

    this.enabled = true;
    this.alwaysWake = true;
    this.isRunning = false;
    this.awaitingFollowupCommand = false;
    this.followupTimer = null;
    this.restartTimer = null;
    this.recognition = null;

    const SpeechRec = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (SpeechRec) {
      this.recognition = new SpeechRec();
      this.recognition.continuous = false;
      this.recognition.interimResults = true;
      this.recognition.lang = 'en-US';
      this.bindEvents();
    }
  }

  setWakeWord(word) {
    this.wakeWord = (word || 'max').trim() || 'max';
  }

  setAlwaysWake(val) {
    this.alwaysWake = Boolean(val);
    if (this.enabled && this.alwaysWake && !this.isRunning) {
      this.start();
    }
  }

  bindEvents() {
    if (!this.recognition) return;

    this.recognition.onstart = () => {
      this.isRunning = true;
      this.onStateChange(this.awaitingFollowupCommand ? 'command' : 'wake');
    };

    this.recognition.onresult = (event) => {
      let combined = '';
      let isFinal = false;

      for (let i = event.resultIndex; i < event.results.length; i++) {
        combined += event.results[i][0].transcript;
        if (event.results[i].isFinal) {
          isFinal = true;
        }
      }

      const transcript = combined.trim();
      if (!transcript) return;

      this.onPartialTranscript(transcript, isFinal);

      if (this.awaitingFollowupCommand) {
        if (isFinal) {
          clearTimeout(this.followupTimer);
          this.awaitingFollowupCommand = false;
          this.onCommandCaptured(transcript);
        }
        return;
      }

      const extracted = extractCommandAfterWakeWord(transcript, this.wakeWord);
      if (extracted.matchedWakeWord) {
        this.onWakeDetected(transcript);

        if (extracted.commandText) {
          if (isFinal) {
            this.onCommandCaptured(extracted.commandText);
          }
        } else if (isFinal) {
          this.awaitingFollowupCommand = true;
          this.onStateChange('command');
          clearTimeout(this.followupTimer);
          this.followupTimer = setTimeout(() => {
            this.awaitingFollowupCommand = false;
            this.onStateChange('wake');
          }, 6000);
        }
      }
    };

    this.recognition.onerror = (event) => {
      this.isRunning = false;
      if (event.error === 'no-speech' || event.error === 'aborted') {
        this.scheduleRestart(250);
        return;
      }
      this.onError(event.error || 'speech_error');
      this.scheduleRestart(1000);
    };

    this.recognition.onend = () => {
      this.isRunning = false;
      if (this.enabled && this.alwaysWake) {
        this.scheduleRestart(220);
      } else {
        this.onStateChange('paused');
      }
    };
  }

  start() {
    this.enabled = true;
    clearTimeout(this.restartTimer);
    if (!this.recognition) {
      this.onError('SpeechRecognition API unavailable on this WebView.');
      this.onStateChange('paused');
      return;
    }
    if (this.isRunning) return;

    try {
      this.recognition.start();
    } catch {
      this.scheduleRestart(350);
    }
  }

  pause() {
    this.enabled = false;
    this.awaitingFollowupCommand = false;
    clearTimeout(this.restartTimer);
    clearTimeout(this.followupTimer);
    try {
      this.recognition?.stop();
    } catch {
      // ignore already stopped
    }
    this.onStateChange('paused');
  }

  toggle() {
    if (this.enabled) {
      this.pause();
    } else {
      this.start();
    }
  }

  triggerCommandWindowNow() {
    this.enabled = true;
    this.awaitingFollowupCommand = true;
    this.onStateChange('command');
    clearTimeout(this.followupTimer);
    this.followupTimer = setTimeout(() => {
      this.awaitingFollowupCommand = false;
      this.onStateChange('wake');
    }, 6500);
    this.start();
  }

  scheduleRestart(delayMs = 250) {
    clearTimeout(this.restartTimer);
    if (!this.enabled || !this.alwaysWake) return;
    this.restartTimer = setTimeout(() => {
      if (!this.isRunning && this.enabled) {
        try {
          this.recognition?.start();
        } catch {
          this.scheduleRestart(500);
        }
      }
    }, delayMs);
  }
}
