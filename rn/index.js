import React from 'react';
import { Platform, requireNativeComponent } from 'react-native';

const Native = Platform.OS === 'android' ? requireNativeComponent('CrossBanner') : null;
const NativeIcon = Platform.OS === 'android' ? requireNativeComponent('CrossIcon') : null;

export default function CrossBanner({ style }) {
  return Native ? <Native style={[{ height: 72, alignSelf: 'stretch' }, style]} /> : null;
}

// Icon-Karte (Android, SDK ab 1.0.7): nur im Menü, in den Einstellungen oder auf Ruhebildschirmen, nicht während einer Spielrunde.
export function CrossIcon({ slot = 'menu', style }) {
  return NativeIcon ? <NativeIcon slot={slot} style={[{ width: 48, height: 48 }, style]} /> : null;
}
