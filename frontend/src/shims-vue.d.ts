declare module '*.vue' {
  import type { DefineComponent } from 'vue'
  const component: DefineComponent<{}, {}, any>
  export default component
}

// Injected by Vite (vite.config.js `define`) from package.json.
declare const __APP_VERSION__: string
