import { defineConfig } from '@playwright/test'

/**
 * 纯逻辑单元测试配置：不启动 webServer，不启动浏览器，不访问网络。
 */
export default defineConfig({
    testDir: './unit-tests',
    timeout: 30_000,
    fullyParallel: true,
    workers: 1,
    retries: 0,
    reporter: [['list']],
})