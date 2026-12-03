<template>
  <div class="login-container" :class="sysData.loginLayout" :style="containerStyle">
    <div class="login-header">
      <div class="login-brand">
        <img class="brand-mark" :src="brandMark" alt="" aria-hidden="true" />
        <div class="brand-copy">
          <div class="login-title" :title="displayName">{{ displayName }}</div>
          <div class="login-subtitle">{{ brand.slogan }}</div>
        </div>
      </div>
    </div>

    <div class="login-form">
      <el-form
        class="form"
        :model="loginForm"
        :rules="rules"
        ref="loginForm"
        label-position="left"
        @submit.native.prevent
      >
        <div class="login-body">
          <img class="form-mark" :src="brandMark" alt="" aria-hidden="true" />
          <h1 class="form-title">欢迎回来</h1>
          <p class="form-subtitle">登录{{ displayName }}，开始今天的门诊</p>
          <el-alert
            class="login-error"
            v-show="isError"
            :title="loginError"
            type="error"
            show-icon
            :closable="false"
          ></el-alert>
          <el-form-item prop="username">
            <el-input
              name="username"
              v-model="loginForm.username"
              autocomplete="username"
              autofocus
              placeholder="用户名"
              prefix-icon="el-icon-user"
              @input="isError = false"
            >
            </el-input>
          </el-form-item>
          <el-form-item prop="password">
            <el-input
              name="password"
              type="password"
              v-model.trim="loginForm.password"
              autocomplete="current-password"
              placeholder="口令"
              prefix-icon="el-icon-lock"
              @input="isError = false"
            >
            </el-input>
          </el-form-item>
          <el-button
            type="primary"
            class="login-submit"
            :loading="showLoading"
            @click.native.prevent="doLogin"
            native-type="submit"
            >登录</el-button
          >
        </div>
      </el-form>
      <div class="graph" :style="graphStyle"></div>
    </div>

    <div class="footer">{{ brand.name }} · {{ brand.product }}</div>

    <el-dialog
      title="登录提醒"
      :visible.sync="dialogVisible"
      width="420px"
      append-to-body
      custom-class="login-clinic-dialog"
    >
      <p class="til">检测到当前账号绑定多个诊所，请选择需要登录的诊所</p>
      <ul>
        <li v-for="(i, ind) in firmList" :key="i.id" @click="firmIndex = ind">
          <p><span v-show="firmIndex === ind"></span></p>
          <p>{{ i.name }}</p>
        </li>
      </ul>
      <div slot="footer" class="dialog-footer">
        <el-button @click="dialogVisible = false">取 消</el-button>
        <el-button type="primary" @click="confirmLogin()">确 定</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import { getToken } from "@/api/auth";
import BaseUI from "@/views/components/baseUI";
import { getLoginSetting, getFirmList } from "@/api/sys/sysSeting.js";
import {
  setLocalToken,
  setLocalCurrentUser,
  setLocalCompanys,
  getLocalRouters,
  setLocalRouters,
  setLocalDataPermisions,
  setLocalSysSetting,
  setLocalCurrentCompany,
  setLocalPersonalTheme,
} from "@/utils/auth";
import { routerTree, handleFamily } from "@/utils/routerTree";
import brand from "@/config/brand";

import backImg from "@/assets/brand/login-bg.jpg";
import loginSubBg from "@/assets/brand/login-panel.jpg";
import brandMark from "@/assets/brand/brand-mark.svg";
import brandLogo from "@/assets/brand/brand-logo.svg";

const _import = require("@/router/_import_" + process.env.NODE_ENV);
const LOGIN_LAYOUTS = ["simple-center", "left-graph", "right-graph"];

export default {
  extends: BaseUI,
  data() {
    return {
      brand,
      brandMark,
      backImg,
      loginSubBg,
      dialogVisible: false,
      firmList: [],
      firmIndex: 0,
      loginForm: {
        username: "",
        password: "",
      },
      rules: {
        username: [
          { required: true, message: "请输入用户名", trigger: "blur" },
        ],
        password: [{ required: true, message: "请输入口令", trigger: "blur" }],
      },
      sysData: {
        sysName: brand.name,
        sysAbbrname: brand.name,
        loginBgcolor: "",
        loginLayout: "simple-center",
        projectLogo: "",
        loginLogo: "",
        sysLogo: brandLogo,
        favicon: "",
      },
      isError: false,
      loginError: "",
    };
  },
  components: {},
  computed: {
    ...Vuex.mapGetters(["showLoading"]),
    displayName() {
      return this.sysData.sysName || brand.name;
    },
    containerStyle() {
      return {
        backgroundColor: this.sysData.loginBgcolor || "#eaf6f9",
        backgroundImage:
          "url(" +
          this.backImg +
          "), linear-gradient(135deg, #f7fcfd 0%, #dff1f5 100%)",
      };
    },
    graphStyle() {
      if (this.sysData.loginLayout === "simple-center") {
        return {};
      }
      return { backgroundImage: "url(" + this.loginSubBg + ")" };
    },
  },
  methods: {
    ...Vuex.mapActions({
      changeSetting: "settings/changeSetting",
    }),

    preloadLoginBackground() {
      if (typeof document === "undefined") {
        return;
      }
      if (document.getElementById("brand-login-bg-preload")) {
        return;
      }
      const link = document.createElement("link");
      link.id = "brand-login-bg-preload";
      link.rel = "preload";
      link.as = "image";
      link.href = this.backImg;
      document.head.appendChild(link);
    },
    persistSysSetting() {
      setLocalSysSetting(this.sysData);
    },
    getSysSetting() {
      // 登录页只读取公开的品牌信息；图片使用本地打包资源
      getLoginSetting()
        .then((response) => {
          if (response.code == 100 && response.data) {
            const result = response.data;
            const name = (result.sysName || "").trim();
            const abbr = (result.sysAbbrname || "").trim();
            this.sysData.sysName = name || brand.name;
            this.sysData.sysAbbrname = abbr || this.sysData.sysName;
            this.sysData.loginBgcolor = result.loginBgcolor || "";
            this.sysData.loginLayout =
              LOGIN_LAYOUTS.indexOf(result.loginLayout) >= 0
                ? result.loginLayout
                : "simple-center";
            this.persistSysSetting();
            this.changeWebTitle(this.sysData.sysAbbrname);
          }
        })
        .catch(() => {
          // 品牌信息是增强项，失败时使用本地默认值，不影响登录
        });
    },
    changeWebTitle(title) {
      document.title = title || brand.name;
    },
    login(id) {
      this.$store.dispatch("setLoading", true);
      getToken(this.loginForm.username, this.loginForm.password, id)
        .then((responseData) => {
          if (responseData.code == 100) {
            this.handleLoginInfo(responseData.data);
          } else {
            this.isError = true;
            this.loginError = responseData.msg;
          }
          this.$store.dispatch("setLoading", false);
        })
        .catch((error) => {
          this.$store.dispatch("setLoading", false);
          this.outputError(error);
        });
    },
    confirmLogin() {
      this.dialogVisible = false;
      this.login(this.firmList[this.firmIndex].id);
    },
    async doLogin() {
      this.$refs["loginForm"].validate(async (valid) => {
        if (valid) {
          const res = await getFirmList(
            this.loginForm.username,
            this.loginForm.password
          );
          setLocalCompanys(res);
          this.firmList = res;
          if (res.length > 1) {
            this.dialogVisible = true;
          } else {
            this.login(res[0] ? res[0].id : "");
          }
        }
      });
    },
    initIndexRouter() {
      let indexRouter = {
        path: "/",
        name: "/",
        component: _import("home/index"),
        children: [...this.generateChildRouters()],
      };
      this.$router.addRoute("/", indexRouter);
    },
    generateChildRouters() {
      let routers = getLocalRouters();
      let routerTreeArr = routerTree(routers);
      if (!routers) {
        return [];
      }

      let childRouters = [];
      for (let router of routers) {
        if (router.code) {
          let routerProps = JSON.parse(router.properties);
          let childRouter = {
            path: router.url,
            name: router.code,
            component: _import(router.code + "/index"),
            meta: {
              name: router.name,
              cssClass: routerProps.cssClass,
              routerId: router.id,
              parentId: router.parent.id,
              family: handleFamily(
                routerTreeArr,
                (item) => item.id === router.id
              ),
              linkUrl: routerProps.linkUrl,
              requiresAuth: routerProps.meta.requiresAuth,
              nameFullPath: routerProps.nameFullPath,
            },
          };
          childRouters.push(childRouter);
        }
      }
      let redirectRouter = {
        path: "redirect",
        component: _import("redirect/index"),
      };
      childRouters.push(redirectRouter);
      return childRouters;
    },
    handleLoginInfo(userData) {
      window.sessionStorage.setItem("User_P", this.loginForm.password);
      setLocalCurrentUser({
        id: userData.userId,
        name: userData.username,
        loginname: userData.loginname,
        company: userData.company,
        department: userData.department,
      });
      setLocalCurrentCompany({
        id: userData.company.id,
        code: userData.company.code,
        name: userData.company.name,
      });
      setLocalToken(userData.token);
      setLocalRouters(userData.routers);
      setLocalDataPermisions(userData.dataPermisions);

      const personalTheme = userData.personalTheme;
      personalTheme.theme = JSON.parse(personalTheme.theme);
      setLocalPersonalTheme(personalTheme);
      this.changeTheme(personalTheme.theme);

      // 初始化首页路由
      this.initIndexRouter();

      const routers = userData.routers; // 当前用户的路由
      if (this.$route.query.redirect) {
        // 判断有无重定向
        const url = this.removeBlock(
          JSON.stringify({ url: this.$route.query.redirect.substring(1) })
        );
        if (routers.includes(url)) {
          // 判断路由是否包含 重定向路径 判断有无权限
          this.$router.push(this.$route.query.redirect);
        }
      }
      this.$router.push("/");
    },
    removeBlock(str) {
      if (str) {
        const reg = /^\{/gi;
        const reg2 = /\}$/gi;
        str = str.replace(reg, "");
        str = str.replace(reg2, "");
        return str;
      } else {
        return str;
      }
    },
    changeTheme(theme) {
      const settings = [
        "theme",
        "headerColor",
        "sidebarColor",
        "backgroundColor",
        "size",
        "style",
        "showTagsView",
        "fixedHeader",
        "showLogo",
      ];
      this.$ELEMENT.size = theme.size;
      settings.forEach((item) => {
        this.handleSetting(item, theme[item]);
      });
    },
    handleSetting(key, value) {
      this.changeSetting({ key, value });
    },
  },
  created: function () {
    this.preloadLoginBackground();
    this.changeWebTitle(brand.name);
    // 先落一份本地品牌设置，保证设置接口异常时首页仍有 logo 与标题
    this.persistSysSetting();
    this.getSysSetting();
  },
};
</script>

<style lang="scss" scoped>
.til {
  margin: 0 auto;
}
ul {
  max-height: 200px;
  overflow-y: auto;
}
ul li {
  display: flex;
  justify-content: left;
  align-items: center;
  padding: 0 50px;
}
ul li p {
  margin-top: 10px;
  margin-bottom: 2px;
}
ul li p:nth-child(1) {
  width: 20px;
  height: 20px;
  border-radius: 50%;
  position: relative;
  border: 1px solid #9db3ba;
  margin-right: 20px;
}
ul li p:nth-child(1) span {
  width: 10px;
  height: 10px;
  position: absolute;
  top: 50%;
  left: 50%;
  transform: translate(-50%, -50%);
  border-radius: 50%;
  background: #018cb7;
}

.login-container {
  --brand-primary: #018cb7;
  --brand-deep: #0b3d4c;
  --brand-text: #12333d;
  --brand-muted: #5f7a83;
  --brand-mist: #eaf6f9;
  position: relative;
  width: 100%;
  height: 100%;
  overflow: auto;
  background-color: var(--brand-mist);
  background-repeat: no-repeat;
  background-position: center;
  background-size: cover;
  z-index: 1001;

  &::before {
    content: "";
    position: absolute;
    inset: 0;
    pointer-events: none;
    background: radial-gradient(
      ellipse at 50% 46%,
      rgba(255, 255, 255, 0.5) 0%,
      rgba(255, 255, 255, 0) 58%
    );
  }

  .login-header {
    position: relative;
    z-index: 1;
    height: 88px;
    width: 88%;
    max-width: 1600px;
    margin: 0 auto;
    display: flex;
    align-items: center;
  }

  .login-brand {
    display: flex;
    align-items: center;
    min-width: 0;
  }

  .brand-mark {
    width: 38px;
    height: 38px;
    margin-right: 12px;
    flex: none;
  }

  .brand-copy {
    min-width: 0;
  }

  .login-title {
    font-size: 22px;
    font-weight: 600;
    line-height: 1.2;
    color: var(--brand-deep);
    letter-spacing: 0.5px;
    max-width: 60vw;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .login-subtitle {
    margin-top: 3px;
    font-size: 12px;
    letter-spacing: 2px;
    color: var(--brand-muted);
  }

  .login-form {
    position: absolute;
    top: 50%;
    left: 50%;
    z-index: 1;
    border-radius: 16px;
    background-color: #fff;
    box-shadow: 0 24px 64px rgba(8, 59, 76, 0.16),
      0 2px 8px rgba(8, 59, 76, 0.06);
  }

  .login-body {
    padding: 38px 36px 34px;
    text-align: center;
  }

  .form-mark {
    display: block;
    width: 48px;
    height: 48px;
    margin: 0 auto 16px;
  }

  .form-title {
    margin: 0 0 8px;
    font-size: 24px;
    font-weight: 600;
    letter-spacing: 0.5px;
    color: var(--brand-deep);
  }

  .form-subtitle {
    margin: 0 0 26px;
    font-size: 13px;
    line-height: 1.6;
    color: var(--brand-muted);
  }

  .login-error {
    margin-bottom: 12px;
  }

  .el-input {
    width: 100%;
  }

  .el-button {
    width: 100%;
  }

  .login-submit {
    height: 44px;
    border: 0;
    border-radius: 10px;
    font-size: 15px;
    letter-spacing: 3px;
    background: linear-gradient(135deg, #0196c1 0%, #01749b 100%);
    box-shadow: 0 10px 22px rgba(1, 140, 183, 0.22);

    &:hover,
    &:focus {
      background: linear-gradient(135deg, #01a6d3 0%, #0180a9 100%);
    }

    &:active {
      box-shadow: 0 6px 14px rgba(1, 140, 183, 0.25);
    }
  }

  /deep/ .el-input__inner {
    height: 44px;
    line-height: 44px;
    border-radius: 10px;
    background: #f8fcfd;
  }

  /deep/ .el-input__prefix {
    display: flex;
    align-items: center;
    color: #7f979f;
  }

  /deep/ .el-form-item {
    margin-bottom: 18px;
  }

  /deep/ .el-alert {
    border-radius: 10px;
    text-align: left;
  }

  .footer {
    position: absolute;
    left: 0;
    right: 0;
    bottom: 24px;
    z-index: 1;
    text-align: center;
    font-size: 12px;
    letter-spacing: 0.5px;
    color: rgba(11, 61, 76, 0.55);
  }
}

.simple-center {
  .login-form {
    width: 420px;
    max-width: calc(100vw - 40px);
    transform: translate(-50%, -50%);
  }

  .graph {
    display: none;
  }
}

.left-graph,
.right-graph {
  .login-form {
    width: 1000px;
    min-width: 1000px;
    margin-top: -250px;
    margin-left: -500px;

    &:after {
      content: "";
      height: 0;
      line-height: 0;
      display: block;
      visibility: hidden;
      clear: both;
    }
  }

  .graph {
    height: 100%;
    min-height: 500px;
    background-position: center;
    background-repeat: no-repeat;
    background-size: cover;
    overflow: hidden;
  }

  .form {
    position: absolute;
    top: 0;
    box-sizing: border-box;
    width: 450px;
    min-height: 500px;
    display: flex;
    justify-content: center;
    align-items: center;
  }

  .login-body {
    width: 80%;
    padding: 0;
    text-align: center;
  }
}

.left-graph .login-form {
  .graph {
    margin-right: 450px;
    border-radius: 16px 0 0 16px;
  }

  .form {
    right: 0;
  }
}

.right-graph .login-form {
  .graph {
    margin-left: 450px;
    border-radius: 0 16px 16px 0;
  }

  .form {
    left: 0;
    float: left;
  }
}

@media (max-width: 900px) {
  .login-container .login-header {
    height: 76px;
  }

  .login-container .login-title {
    font-size: 19px;
  }

  .login-container .login-subtitle {
    letter-spacing: 1px;
  }
}

@media (max-width: 480px) {
  .login-container .login-header {
    height: 68px;
    width: 92%;
  }

  .login-container .brand-mark {
    width: 32px;
    height: 32px;
    margin-right: 9px;
  }

  .login-container .login-title {
    font-size: 18px;
  }

  .login-container .login-body {
    padding: 30px 22px 26px;
  }

  .login-container .form-title {
    font-size: 22px;
  }

  .login-container .form-subtitle {
    margin-bottom: 22px;
    font-size: 12px;
  }

  .login-container .footer {
    bottom: 16px;
    font-size: 11px;
  }
}

@media (max-height: 680px) {
  .simple-center .login-form {
    top: 48%;
  }

  .simple-center .login-body {
    padding-top: 28px;
    padding-bottom: 26px;
  }

  .simple-center .form-mark {
    width: 40px;
    height: 40px;
    margin-bottom: 10px;
  }

  .simple-center .form-subtitle {
    margin-bottom: 18px;
  }
}
</style>
