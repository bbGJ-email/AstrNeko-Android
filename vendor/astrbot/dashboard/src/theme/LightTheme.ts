import type { ThemeTypes } from '@/types/themeTypes/ThemeType';

// Nekolux web console palette (OKLCH design tokens from Nekolux-Reborn's styles.css converted to sRGB hex).
const PurpleTheme: ThemeTypes = {
  name: 'PurpleTheme',
  dark: false,
  variables: {
    'border-color': '#e6e4e9',
    'carousel-control-size': 10
  },
  colors: {
    primary: '#8561bd',
    secondary: '#6d4fa3',
    info: '#0ea5e9',
    success: '#23ba7d',
    accent: '#eee7fd',
    warning: '#ecaa0b',
    error: '#e62c2c',
    lightprimary: '#f0ecf7',
    lightsecondary: '#e0dbed',
    lightsuccess: '#e6f7ef',
    lighterror: '#fce8e8',
    lightwarning: '#fdf3da',
    primaryText: '#161616',
    secondaryText: '#636363',
    darkprimary: '#6d4fa3',
    darksecondary: '#41305e',
    borderLight: '#e6e4e9',
    border: '#e6e4e9',
    inputBorder: '#b9b4c2',
    containerBg: '#fbfafd',
    surface: '#fefdfe',
    'on-surface-variant': '#f0eff3',
    facebook: '#4267b2',
    twitter: '#1da1f2',
    linkedin: '#0e76a8',
    gray100: '#f0eff3',
    primary200: '#c9b3ef',
    secondary200: '#d9cbef',
    background: '#fbfafd',
    overlay: '#ffffffaa',
    codeBg: '#edecf0',
    preBg: 'rgb(245, 243, 249)',
    code: 'rgb(22, 22, 22)',
    chatMessageBubble: '#eee7fd',
    mcpCardBg: '#f5f1fb',
  }
};

export { PurpleTheme };
