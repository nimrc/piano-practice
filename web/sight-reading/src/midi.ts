export type MidiStatus =
  | { kind: 'unsupported' }
  | { kind: 'denied'; error: string }
  | { kind: 'ready'; inputs: string[] };

/** Status bytes that carry a key; 0xFE Active Sensing and other system bytes fall outside. */
export function parseNoteOn(data: Uint8Array): number | null {
  if (data.length < 3) return null;
  const type = data[0] & 0xf0;
  // Note On with velocity 0 is a release.
  return type === 0x90 && data[2] > 0 ? data[1] : null;
}

/** Listens on every MIDI input for Note On. Only reads: nothing is ever sent to an output. */
export async function connectMidi(onNote: (midi: number) => void, onStatus: (s: MidiStatus) => void): Promise<void> {
  if (!('requestMIDIAccess' in navigator)) {
    onStatus({ kind: 'unsupported' });
    return;
  }
  let access: MIDIAccess;
  try {
    access = await navigator.requestMIDIAccess({ sysex: false });
  } catch (e) {
    onStatus({ kind: 'denied', error: e instanceof Error ? e.message : String(e) });
    return;
  }
  const bind = () => {
    const names: string[] = [];
    access.inputs.forEach((input) => {
      input.onmidimessage = (ev) => {
        if (!ev.data) return;
        const midi = parseNoteOn(ev.data);
        if (midi !== null) onNote(midi);
      };
      if (input.state === 'connected') names.push(input.name ?? input.id);
    });
    onStatus({ kind: 'ready', inputs: names });
  };
  access.onstatechange = bind;
  bind();
}
