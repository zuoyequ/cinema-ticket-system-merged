// pages/work-index/work-index.js
const movieSearch = require('../../utils/movie-search.js');
Page({
  ...movieSearch,

  /**
   * 页面的初始数据
   */
  data: {
    isSearch:true,
    isClear:false,
    val:'',
    searching: false,
    searchDone: false,
    tab:[
      {name:'正在热映',isclick:true},
      {name:'即将上映',isclick:false},
    ],
    active:'0',
  },
  buyTicket:function(e){
    let _this=this;
    var index=e.currentTarget.dataset.index;
    console.log(index)
    wx.navigateTo({
      url: '/pages/buyTicket/buyTicket?index='+index,
    })
  },
  changetab:function(e){
    let _this=this;
    this.setData({
      active:e.currentTarget.dataset.index
    })
    var index=e.currentTarget.dataset.index;
    var oldlist=this.data.tab
    for(let i=0;i<oldlist.length;i++){
      oldlist[i].isclick=false
      oldlist[index].isclick=true
    }
    _this.setData({
      tab:oldlist
    })
  },
  gotoIntroduction(e){
    let _this=this;
    var id=e.currentTarget.dataset.index;
    console.log(id)
    wx.navigateTo({
      url: '/pages/Introduction/Introduction?id='+id,
    })
  },
  
  /**
   * 生命周期函数--监听页面加载
   */
  onLoad(options) {
    this._searchDisposed = false;
    this.setData({id: wx.getStorageSync('id')});
    this.loadMovieList();
  },

  /**
   * 生命周期函数--监听页面初次渲染完成
   */
  onReady() {

  },

  /**
   * 生命周期函数--监听页面显示
   */
  onShow() {
    if(typeof this.getTabBar==='function' && this.getTabBar()){
      this.getTabBar().setData({
          selected:"05"
      })
  }

  },

  /**
   * 生命周期函数--监听页面隐藏
   */
  onHide() {

  },

  /**
   * 生命周期函数--监听页面卸载
   */
  onUnload() {
    this._searchDisposed = true;
    this._searchVersion = (this._searchVersion || 0) + 1;

  },

  /**
   * 页面相关事件处理函数--监听用户下拉动作
   */
  onPullDownRefresh() {

  },

  /**
   * 页面上拉触底事件的处理函数
   */
  onReachBottom() {

  },

  /**
   * 用户点击右上角分享
   */
  onShareAppMessage() {

  }
})
