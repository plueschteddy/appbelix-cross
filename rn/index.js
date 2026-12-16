import React from 'react';
import { Platform, requireNativeComponent } from 'react-native';

const Native = Platform.OS === 'android' ? requireNativeComponent('CrossBanner') : null;

export default function CrossBanner({ style }) {
  return Native ? <Native style={[{ height: 72, alignSelf: 'stretch' }, style]} /> : null;
}
