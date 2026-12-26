import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'
import { VitePWA } from 'vite-plugin-pwa'

export default defineConfig({
  base: process.env.BASE_PATH || '/',
  plugins: [react(), VitePWA({
    registerType: 'prompt',
    manifest: {
      id: './', name: 'Counting Metronome', short_name: 'Metronome',
      description: 'An offline metronome with spoken counting and rhythm patterns.',
      start_url: './', scope: './', display: 'standalone',
      background_color: '#101c25', theme_color: '#101c25',
      icons: [
        { src: 'icons/icon-192.png', sizes: '192x192', type: 'image/png' },
        { src: 'icons/icon-512.png', sizes: '512x512', type: 'image/png', purpose: 'any' },
        { src: 'icons/icon-maskable-512.png', sizes: '512x512', type: 'image/png', purpose: 'maskable' },
      ],
    },
    workbox: { globPatterns: ['**/*.{js,css,html,png,svg,wav}'] },
  })],
})
