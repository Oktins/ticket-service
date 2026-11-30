import react from '@vitejs/plugin-react'
import { defineConfig } from 'vitest/config'

export default defineConfig({
  plugins: [react()],
  build: {
    rolldownOptions: {
      output: {
        codeSplitting: {
          includeDependenciesRecursively: false,
          // Группы по пакетам: дробление одного vendor-чанка по maxSize разрывало
          // циклические зависимости antd и ломало порядок инициализации модулей.
          groups: [
            { name: 'react', test: /node_modules\/(react|react-dom|react-router|scheduler)\// },
            { name: 'rc', test: /node_modules\/(@rc-component|rc-[^/]+)\// },
            {
              name: 'charts',
              test: /node_modules\/(recharts|@reduxjs|redux|redux-thunk|reselect|immer)\//,
            },
            { name: 'ant-design', test: /node_modules\/@ant-design\// },
            { name: 'vendor', test: /node_modules\/(?!antd\/)/ },
          ],
        },
      },
    },
  },
  server: {
    proxy: {
      '/api': {
        target: 'http://localhost:8081',
        changeOrigin: true,
      },
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: './src/test/setup.ts',
    include: ['src/**/*.{test,spec}.{ts,tsx}'],
    passWithNoTests: true,
  },
})
