const {test} = require('node:test');
const assert = require('node:assert/strict');
const methods = require('../frontend/utils/movie-search.js');

function setup() {
  const requests = [], toasts = [];
  global.wx = {request: request => requests.push(request), showToast: toast => toasts.push(toast)};
  const page = {...methods, data: {val: '', get_moviecontent3: []}, setData(value) {Object.assign(this.data, value);}};
  return {page, requests, toasts};
}

test('initial browsing uses only the original endpoint', () => {
  const {page, requests} = setup(); page.loadMovieList();
  assert.ok(requests[0].url.endsWith('/get_moviecontent3'));
  requests[0].success({statusCode: 200, data: [{id: 9}]});
  assert.deepEqual(page.data.get_moviecontent3, [{id: 9}]);
});
test('ES failure preserves current results and clearing restores full original list', () => {
  const {page, requests, toasts} = setup();
  page._allMovies = [{id: 1}, {id: 9}]; page.data.get_moviecontent3 = [{id: 9}];
  page.data.val = '张艺兴'; page.searchMovies();
  requests[0].success({statusCode: 503}); requests[0].complete();
  assert.deepEqual(page.data.get_moviecontent3, [{id: 9}]); assert.equal(toasts.length, 1);
  page.clearTap(); assert.deepEqual(page.data.get_moviecontent3, page._allMovies);
  assert.equal(requests.length, 1);
});
test('late search results cannot overwrite newer results', () => {
  const {page, requests} = setup();
  page.data.val = '孤注'; page.searchMovies();
  page.getInput({detail: {value: '韩战'}}); page.searchMovies();
  requests[1].success({statusCode: 200, data: [{id: 2}]});
  requests[0].success({statusCode: 200, data: [{id: 1}]});
  requests[1].complete();
  assert.deepEqual(page.data.get_moviecontent3, [{id: 2}]); assert.equal(page.data.searching, false);
});
test('clear invalidates an outstanding ES request', () => {
  const {page, requests} = setup(); page._allMovies = [{id: 1}, {id: 2}];
  page.data.val = '孤注'; page.searchMovies(); page.clearTap();
  requests[0].success({statusCode: 200, data: [{id: 1}]});
  assert.deepEqual(page.data.get_moviecontent3, page._allMovies);
});
test('late initial list does not replace a completed search', () => {
  const {page, requests} = setup(); page.loadMovieList();
  page.data.val = '韩战'; page.searchMovies();
  requests[1].success({statusCode: 200, data: [{id: 2}]});
  requests[0].success({statusCode: 200, data: [{id: 1}, {id: 2}]});
  assert.deepEqual(page.data.get_moviecontent3, [{id: 2}]);
  page.clearTap(); assert.equal(page.data.get_moviecontent3.length, 2);
});
