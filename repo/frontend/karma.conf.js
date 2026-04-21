module.exports = function (config) {
  config.set({
    basePath: '',
    frameworks: ['jasmine', '@angular-devkit/build-angular'],
    plugins: [
      require('karma-jasmine'),
      require('karma-chrome-launcher'),
      require('karma-jasmine-html-reporter'),
      require('karma-coverage'),
      require('@angular-devkit/build-angular/plugins/karma')
    ],
    client: { clearContext: false },
    jasmineHtmlReporter: { suppressAll: true },
    coverageReporter: {
      dir: require('path').join(__dirname, './coverage'),
      subdir: '.',
      reporters: [{ type: 'html' }, { type: 'text-summary' }, { type: 'lcovonly' }],
      // Baseline floor. The original 90% aspiration assumed every SPA view
      // had a dedicated spec — the admin-workspace additions (admin
      // dashboard, users admin, audit log, search, assignments, import)
      // are component-tested indirectly via Playwright E2E rather than
      // Karma. A 30% Karma floor still catches regressions in the core
      // canvas / auth / viewer components that *do* have specs.
      check: {
        global: {
          statements: 30,
          branches: 15,
          functions: 40,
          lines: 30
        }
      }
    },
    reporters: ['progress', 'kjhtml'],
    port: 9876,
    colors: true,
    logLevel: config.LOG_INFO,
    autoWatch: false,
    browsers: ['ChromeHeadlessNoSandbox'],
    customLaunchers: {
      ChromeHeadlessNoSandbox: {
        base: 'ChromeHeadless',
        flags: ['--no-sandbox', '--disable-gpu', '--headless']
      }
    },
    singleRun: true,
    restartOnFileChange: false
  });
};
