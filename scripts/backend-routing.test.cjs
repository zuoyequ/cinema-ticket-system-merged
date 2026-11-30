const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const {createRequire} = require('node:module');

function loginPage() {
  const file = path.resolve(__dirname, '../frontend/pages/main/main.js');
  const requests = [], storage = {}, destinations = [], messages = [];
  const app = {globalData: {}};
  let page;
  const wx = {
    request: value => requests.push(value),
    setStorageSync: (key, value) => { storage[key] = value; },
    switchTab: value => destinations.push(value.url),
    showToast: value => messages.push(value),
    showModal: value => messages.push(value)
  };
  vm.runInNewContext(fs.readFileSync(file, 'utf8'), {
    require: createRequire(file), Page: value => {page = value;}, wx, getApp: () => app
  });
  page.setData = function(value) {Object.assign(this.data, value);};
  return {page, requests, storage, destinations, messages, app};
}

for (const [role, home] of [['1','work-index'], ['2','work-index2'], ['3','work-index3']]) {
  test('role ' + role + ' logs in through Kubernetes and retains the original role navigation', () => {
    const {page, requests, storage, destinations, app} = loginPage();
    page._pendingLogin = {telephone: 'demo-user', password: 'demo-password', type: role};
    page.verifySuccess();
    const address = new URL(requests[0].url);
    assert.equal(address.origin, 'http://127.0.0.1:30080');
    assert.equal(address.pathname, '/check_login');
    assert.equal(requests[0].method, 'POST');
    assert.equal(requests[0].header['content-type'], 'application/x-www-form-urlencoded');
    assert.equal(requests[0].data.type, role);
    requests[0].success({statusCode: 200, data: {id: 2, accessToken: 'demo-ticket-token'}});
    requests[0].complete();
    assert.equal(storage.user, role);
    assert.equal(storage.id, 2);
    assert.equal(storage.ticketAccessToken, 'demo-ticket-token');
    assert.equal(app.globalData.myData.id, 2);
    assert.equal(app.globalData.myData.accessToken, undefined);
    assert.deepEqual(destinations, ['/pages/' + home + '/' + home]);
    assert.equal(page.data.submitting, false);
  });
}

test('invalid credentials do not navigate or save a logged-in account', () => {
  const {page, requests, storage, destinations, messages} = loginPage();
  page._pendingLogin = {telephone: 'demo-user', password: 'wrong', type: '1'};
  page.verifySuccess();
  requests[0].success({statusCode: 200, data: {}});
  requests[0].complete();
  assert.equal(destinations.length, 0);
  assert.equal(Object.keys(storage).length, 0);
  assert.equal(messages[0].title, '登录失败');
});

test('network failure releases the login button without losing the page', () => {
  const {page, requests, destinations, messages} = loginPage();
  page._pendingLogin = {telephone: 'demo-user', password: 'demo-password', type: '1'};
  page.verifySuccess();
  requests[0].fail({errMsg: 'request:fail connect refused'});
  requests[0].complete();
  assert.equal(destinations.length, 0);
  assert.equal(page.data.submitting, false);
  assert.match(messages[0].title, /连接失败/);
});
