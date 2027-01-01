import type { ThemeTypes } from '@/types/themeTypes/ThemeType';

// Nekolux web console dark palette (OKLCH design tokens from Nekolux-Reborn's styles.css converted to sRGB hex).
const PurpleThemeDark: ThemeTypes = {
  name: 'PurpleThemeDark',
  dark: true,
  variables: {
    'border-color': '#333237',
    'carousel-control-size': 10
  },
  colors: {
    primary: '#c3a6f6',
    secondary: '#d8bfff',
    info: '#38bdf8',
    success: '#2fc183',
    accent: '#2d233e',
    warning: '#f3b01d',
    error: '#e6443d',
    lightprimary: '#29252f',
    lightsecondary: '#2d233e',
    lightsuccess: '#14291f',
    lighterror: '#331a1a',
    lightwarning: '#332a12',
    primaryText: '#f2f2f2',
    secondaryText: '#989898',
    darkprimary: '#a98be0',
    darksecondary: '#d8bfff',
    borderLight: '#333237',
    border: '#333237',
    inputBorder: '#6b6674',
    containerBg: '#17161a',
    surface: '#212025',
    'on-surface-variant': '#2b2a2e',
    facebook: '#4267b2',
    twitter: '#1da1f2',
    linkedin: '#0e76a8',
    gray100: '#29272c',
    primary200: '#cdb7f4',
    secondary200: '#d8bfff',
    background: '#17161a',
    overlay: '#0a0a0acc',
    codeBg: '#2b2a2e',
    preBg: 'rgb(23, 22, 26)',
    code: '#f2f2f2',
    chatMessageBubble: '#2d233e',
    mcpCardBg: '#212025',
  }
};

export { PurpleThemeDark };
