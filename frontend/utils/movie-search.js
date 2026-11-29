const { API_BASE_URL } = require("./api.js");
// Shared by ordinary, member and administrator homepages.
// Browsing and clearing keywords always use the original movie-list endpoint/cache.
module.exports = {
  getInput(e) {
    this._searchVersion = (this._searchVersion || 0) + 1;
    const val = e.detail.value;
    this.setData({val, isSearch: !val.length, isClear: !!val.length, searching: false});
    if (!val.trim()) this.restoreMovies();
  },
  clearTap() {
    this._searchVersion = (this._searchVersion || 0) + 1;
    this.setData({val: '', isSearch: true, isClear: false, searching: false});
    this.restoreMovies();
  },
  restoreMovies() {
    this.setData({searchDone: false});
    if (this._allMovies) this.setData({get_moviecontent3: this._allMovies});
    else this.loadMovieList();
  },
  loadMovieList() {
    wx.request({
      url: API_BASE_URL + "/get_moviecontent3",
      success: (res) => {
        if (this._searchDisposed) return;
        if (res.statusCode === 200 && Array.isArray(res.data)) {
          this._allMovies = res.data;
          if (!this.data.val.trim()) this.setData({get_moviecontent3: res.data});
        } else wx.showToast({title: '电影列表加载失败', icon: 'none'});
      },
      fail: () => {
        if (!this._searchDisposed) wx.showToast({title: '电影列表连接失败', icon: 'none'});
      }
    });
  },
  searchMovies() {
    if (!this.data.val.trim()) { this.clearTap(); return; }
    const version = this._searchVersion = (this._searchVersion || 0) + 1;
    this.setData({searching: true});
    const current = () => !this._searchDisposed && version === this._searchVersion;
    wx.request({
      url: API_BASE_URL + "/api/search/movies",
      data: {keyword: this.data.val.trim(), size: 20},
      success: (res) => {
        if (!current()) return;
        if (res.statusCode === 200 && Array.isArray(res.data)) {
          this.setData({get_moviecontent3: res.data, searchDone: true});
        } else wx.showToast({title: '搜索暂不可用，可清空关键词继续浏览', icon: 'none', duration: 2500});
      },
      fail: () => {
        if (current()) wx.showToast({title: '搜索连接失败，可清空关键词继续浏览', icon: 'none'});
      },
      complete: () => { if (current()) this.setData({searching: false}); }
    });
  }
};
