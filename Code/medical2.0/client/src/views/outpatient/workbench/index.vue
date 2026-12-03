
<template>
  <div>
    <!-- 当前叫号 + 候诊号码（医生主动叫号，大屏同步） -->
    <el-row class="queue-strip-row">
      <el-col :span="24">
        <div class="queue-strip" :class="{ 'is-calling': !!queueCurrent }">
          <span class="queue-strip-title">叫号</span>
          <el-select
            v-if="!queueCurrentUserIsDoctor"
            v-model="queueDoctorId"
            size="mini"
            class="queue-doctor-select"
            placeholder="选择医生"
            @change="onQueueDoctorChange">
            <el-option
              v-for="doc in queueDoctors"
              :key="doc.doctorId"
              :label="doc.doctorName + (doc.waiting ? '（候诊' + doc.waiting + '）' : '')"
              :value="doc.doctorId">
            </el-option>
          </el-select>
          <span v-if="queueCurrent" class="queue-current">
            当前 <b>{{ queueCurrent.ticketNo }}</b> {{ queueCurrent.patientName }}
          </span>
          <span v-else class="queue-idle">当前暂无叫号</span>
          <span class="queue-waiting" v-if="queueWaiting > 0">
            候诊 {{ queueWaiting }} 人
            <span v-if="queueWaitingNos.length" class="queue-waiting-nos">（{{ queueWaitingNos.join('  ') }}）</span>
          </span>
          <span class="queue-actions">
            <el-button size="mini" type="primary" @click="callNextPatient">叫下一位</el-button>
            <el-button size="mini" v-if="queueCurrent" @click="recallCurrent">重呼</el-button>
            <el-button size="mini" v-if="queueCurrent" @click="passCurrent">过号</el-button>
          </span>
        </div>
      </el-col>
    </el-row>
    <el-row :gutter="10" class="rowcrad">
      <el-col  :lg="6" :xs="12" :sm="6" v-if="TobeseenList.length>0">
        <el-card class="box-card" shadow="always">
          <workbench-form ref='workbenchForm' @typeclick="typeclickload"></workbench-form>
          <div class="card-header">
            <span class="cartitle" >待就诊</span>
            <div>
              <el-button style=" padding: 3px 0" type="text" @click="btnoverlookidlist('djz')">忽略全部</el-button>
            <el-badge :value="Totalsums<10?Totalsums:'10+'" class="badgeitem" v-show="Totalsums>0"  @click.native="onCreatePatient('djz')"></el-badge>
            </div>
          </div>
        <div v-for="(item,index) in TobeseenList.slice(0, 3)" :key="index" class="text" >
          <a  @click="skiptobeseen(item.patientId.id,'djz')"  class="cara1">
            <span v-if="queueMap[item.id]" class="queue-no">{{ queueMap[item.id] }}</span>{{ index + 1 }}. {{ item.patientId.name }} / {{ item.patientId.gender.name }} / {{ item.patientId.birthdayText }}岁
          </a>
          <span class="cara2">
            <a v-if="queueMap[item.id]" @click="callPatient(item)">叫号</a>
            <a @click="skiptobeseen(item.patientId.id,'djz')" >就诊</a>
            <a @click="btnoverlook(item.id,'djz')"  style="margin-left:5px;">忽略</a>
          </span></div>
      </el-card>
      </el-col>
      <el-col  :lg="6" :xs="12" :sm="6" v-if="PatientchargeList.length>0">
        <el-card class="box-card" shadow="always">
        <workbench-form ref='workbenchForm' @typeclick="typeclickload"></workbench-form>
          <div class="card-header">
            <span class="cartitle">待收费</span>
            <div>
              <el-button style=" padding: 3px 0" type="text" @click="btnoverlookidlist('dsf')">忽略全部</el-button>
            <el-badge :value="Patientchargesum<10?Patientchargesum:'10+'" class="badgeitem"  @click.native="onCreatePatient('dsf')"></el-badge>
            </div>
          </div>
        <div v-for="(item,index) in PatientchargeList.slice(0, 3)" :key="index"  class="text" >
          <a @click="skiptobeseen(item.patient.id,'dsf')"  class="cara1">{{ item.displaycontent }}</a><span class="cara2"><a  @click="skiptobeseen(item.patient.id,'dsf')" >查看</a>
          <a @click="btnoverlook(item.id,'dsf')" style="margin-left:5px;">忽略</a></span></div>
      </el-card></el-col>
      <el-col  :lg="6" :xs="12" :sm="6" v-if="listdispensingcounts.length>0" >
        <el-card class="box-card" shadow="always">
          <workbench-form ref='workbenchForm' @typeclick="typeclickload"></workbench-form>
          <div class="card-header">
            <span class="cartitle">待发药</span>
            <div>
              <el-button style=" padding: 3px 0" type="text" @click="btnoverlookidlist('dfy')">忽略全部</el-button>
            <el-badge :value="dispensingsum<10?dispensingsum:'10+'"  class="badgeitem"  @click.native="onCreatePatient('dfy')"></el-badge>
            </div>
          </div>
        <div v-for="(item,index) in listdispensingcounts.slice(0, 3)" :key="index"  class="text" >
          <a  @click="skiptobeseen(item.patient.id,'dfy')"  class="cara1">{{ item.displaycontent }}</a><span class="cara2"><a @click="skiptobeseen(item.patient.id,'dfy')"  >查看</a>
          <a  @click="btnoverlook(item.id,'dfy')"  style="margin-left:5px;">忽略</a></span></div>
      </el-card></el-col>
        <el-col  :lg="6" :xs="12" :sm="6"  v-if="patientcurecounts.length>0" ><el-card class="box-card" shadow="always">
        <workbench-form ref='workbenchForm' @typeclick="typeclickload"></workbench-form>
          <div class="card-header">
            <span class="cartitle">待治疗</span>
            <div>
              <el-button style=" padding: 3px 0" type="text" @click="btnoverlookidlist('dzl')">忽略全部</el-button>
            <el-badge :value="patientcuresum<10?patientcuresum:'10+'" class="badgeitem"  @click.native="onCreatePatient('dzl')"></el-badge>
            </div>
          </div>
        <div v-for="(item,index) in patientcurecounts.slice(0, 3)" :key="index"  class="text" >
          <a @click="skiptobeseen(item.patient.id,'dzl')"  class="cara1">{{ item.displaycontent }}</a><span class="cara2">
            <a  @click="skiptobeseen(item.patient.id,'dzl')">就诊</a>
            <a  @click="btnoverlook(item.id,'dzl')"  style="margin-left:5px;">忽略</a></span></div>
      </el-card></el-col>
      <el-col  :lg="6" :xs="12" :sm="6" v-if="patientdsylistcounts.length>0" ><el-card class="box-card" shadow="always">
        <workbench-form ref='workbenchForm' @typeclick="typeclickload"></workbench-form>
          <div class="card-header">
            <span class="cartitle">待输液</span>
            <div>
              <el-button style=" padding: 3px 0" type="text" @click="btnoverlookidlist('dsy')">忽略全部</el-button>
            <el-badge :value="patientdsylistsums<10?patientdsylistsums:'10+'" class="badgeitem"  @click.native="onCreatePatient('dsy')"></el-badge>
            </div>
          </div>
        <div v-for="(item,index) in patientdsylistcounts.slice(0, 3)" :key="index"  class="text" >
          <a @click="skiptobeseen(item.patient.id,'dsy')"  class="cara1">{{ item.displaycontent }}</a><span class="cara2">
            <a  @click="skiptobeseen(item.patient.id,'dsy')" >就诊</a>
            <a  @click="btnoverlook(item.id,'dsy')"  style="margin-left:5px;">忽略</a></span></div>
      </el-card></el-col>
      <el-col  :lg="6" :xs="12" :sm="6" v-if="jyjctotal>0" ><el-card class="box-card" shadow="always">
        <workbench-form ref='workbenchForm' @typeclick="typeclickload"></workbench-form>
          <div class="card-header">
            <span class="cartitle">待检验检查</span>
            <div>
              <el-button style=" padding: 3px 0" type="text" @click="btnoverlookidlist('djyjc')">忽略全部</el-button>
            <el-badge :value="jyjctotal<10?jyjctotal:'10+'" class="badgeitem"  @click.native="onCreatePatient('djyjc')"></el-badge>
            </div>
          </div>
        <div v-for="(item,index) in jyjclistcounts.slice(0, 3)" :key="index"  class="text" >
          <a @click="skiptobeseen(item.patient.id,'djyjc')"  class="cara1">{{ item.patient.name }} / {{ item.patient.age }} / {{ item.name }}</a><span class="cara2">
            <a  @click="skiptobeseen(item.patient.id,'djyjc')" >就诊</a>
            <a  @click="btnoverlook(item.registration.id,'djyjc')"  style="margin-left:5px;">忽略</a></span></div>
      </el-card></el-col>
      </el-row>
    <el-row :gutter="10" class="rowcrad">
        <el-col :lg="6" :xs="12" :sm="6">
          <home-card :total="reviewTotal" :data="reviewList"
                     @clear-all='onClearAll'
                     @open-all='onOpenAll'
                     @click-content='onClickContent'
                     @click-one='onClickOne'
                     @click-two='onClickTwo'
          ></home-card>
        </el-col>
      </el-row>
  </div>
</template>

<script>
  import WorkbenchForm from './workbenchForm'
  import MainUI from '@/views/components/mainUI'
  import { updateNotShowById } from '@/api/outpatient/recipelInfo'
  import { getMyQueue, callNext, callRegistration, recallTicket, passTicket } from '@/api/queue'
  import History from '@/views/components/history'
  import {
    listdispensingPages,
    listSchedulesPage,
    updateoverlockidlist,
    updateoverlockids,
  } from "@/api/workbench/Schedules";
  import moment from "moment";
  import {listInspectionCheckPage} from '@/api/cure/inspectionCheck'
  import { listRecipelInfoReviewPage } from '@/api/outpatient/recipelInfoReview'
  import {Loading} from 'element-ui'
  import HomeCard from "./components/homeCard";

  export default {
  extends: MainUI,
  components: {
    HomeCard,
    WorkbenchForm,
    History
  },
  data(){
return{
//  permission: {
//         view: false,
//         add: false,
//         edit: false,
//         remove: false,
//         export: false
//       },

      //今日待就诊患者列表
      TobeseenList: [],

      //今日叫号状态（支持医生/管理员切换医生）
      queueDoctorId: null,
      queueDoctorName: '',
      queueDoctors: [],
      queueCurrentUserIsDoctor: false,
      queueCurrent: null,
      queueTickets: [],
      queueWaiting: 0,
      queueWaitingNos: [],
      queueTimer: null,

      //今日待就诊患者总数
      Totalsums: "",
      //搜索患者信息
      SearchPatientInfo: "",
      //就诊搜索条件
      SearchPreModel: {
        columnName: "",
        limit: 10,
        offset: 0,
        order: "",

      },

       //待发药新的传参实体类
      PageRegistration: {
        columnName: "",
        limit: 0,
        offset: 0,
        order: "desc",
        companyId: "",
        recipeStatus: "0",
        updateDate: "2022-06-01 00:00:00",
        status: "registrationStatus_1",
        chargeStatus: 1,
        dispensionStatus: 0,
        recipelType:'recipelType_3',
        patientName:'',
        patientCode:'',
        overlook:'',
      },
      //待发药数据
      listdispensingcounts:[],
      //待发药总人数
      dispensingsum:0,

      //待收费
       //新的传参实体类
      patientQueryCondition: {
        columnName: "",
        limit: 0,
        offset: 0,
        order: "",
        companyId: "",
        recipeStatus: "0",
        updateDate: "2022-06-01 00:00:00",
        status: "registrationStatus_1",
        chargeStatus: "",
        dispensionStatus:3,
        patientName:null,
        patientCode:null,
        overlook:'',
      },
      //待收费数据
      PatientchargeList:[],
      Patientchargesum:0,
//待治疗
      patientcure: {
        columnName: "",
        limit: 0,
        offset: 0,
        order: "",
        companyId: "",
        recipeStatus: "0",
        updateDate: "2022-06-01 00:00:00",
        status: "registrationStatus_1",
        chargeStatus: "",
        dispensionStatus:3,
        patientName:null,
        patientCode:null,
        recipelType:'recipelType_10',
        cureType:0,
        overlook:"",
      },
      patientcurecounts:[],
      patientcuresum:0,


     //待输液
     patientdsylist: {
        columnName: "",
        limit: 0,
        offset: 0,
        order: "",
        companyId: "",
        recipeStatus: "0",
        updateDate: "2022-06-01 00:00:00",
        status: "registrationStatus_1",
        chargeStatus: 1,
        dispensionStatus:1,
        patientName:null,
        patientCode:null,
        recipelType:'recipelType_11',
        infuseType:0,
        overlook:"",
      },
      patientdsylistcounts:[],
      patientdsylistsums:0,

      //待检验检查
      searchjyjc: {
        params: [
          {columnName: 'company_id', queryType: '=', value: currentUser.company.id},
          {columnName: 'status', queryType: '=', value: "0"},
          {columnName:'registration.overlook', queryType: '=', value: "0"},
          ],
        offset: 0,
        limit: 10,
		columnName: '',      // 排序字段名
        order: ''            // 排序
      },
      jyjclistcounts:[],
      jyjctotal:0,

    //处方审查结果
    reviewTotal: 0,
    reviewList: [],
    reviewSearch: {
      params: [],
      offset: 0,
      limit: 3,
      columnName: '',       // 排序字段名
      order: ''             // 排序
    }
}
  },
  methods:{
typeclickload(obj){
  switch(obj){
    case "djz":
this.GetPreparePatientList();
      break;
      case "dsf":
this.selectPatientchargeList();
      break;
      case "dfy":
this.GetDispensingTable();
      break;
      case "dzl":
this.selectcurePatientList();
      break;
      case "dsy":
this.selectpatientdsylist();
      break;
      case "djyjc":
this.selectpatientdjyjclist();
      break;
  }
    },
//获取待就诊患者列表
    GetPreparePatientList() {
      this.Totalsums=0;
      this.TobeseenList=[];
      let params = [
        {
          columnName: "company_id",
          queryType: "=",
          value: this.Company.id,
        },
        {
          columnName: "status",
          queryType: "=",
          value: "",
        },
        {
          columnName: "doctor_id",
          queryType: "=",
          value: this.queueDoctorId || this.UserId,
        },
        {
          columnName: "overlook",
          queryType: "=",
          value: "0",
        },
      ];

      this.SearchPreModel.params = params;
      this.SearchPreModel.params[1].value = "registrationStatus_0";//待就诊
      listSchedulesPage(this.SearchPreModel).then((responseData) => {
        if (responseData.code == 100) {
          this.Totalsums = responseData.data.total;

          if (responseData.data.rows) {
            this.TobeseenList=responseData.data.rows
            responseData.data.rows.forEach((element) => {
              let birthday = element.patientId.birthday;
              if (birthday) {
                const duration = moment.duration(moment().diff(birthday));
                element.patientId.birthdayText = duration.years();
              } else {
                element.patientId.birthdayText = "--";
              }
              // element.formatUpdateDate = moment(element.updateDate).format(
              //   "MM/DD HH:mm"
              // );
            });
          }
          this.PreparePatientList = responseData.data.rows;
        }
      });
    },
//获取待发药列表
GetDispensingTable() {
  this.dispensingsum=0;
  this.listdispensingcounts=[];
 this.PageRegistration.overlook="0",
 this.PageRegistration.columnName="return_date",
 this.PageRegistration.limit=10,
 this.PageRegistration.offset=0,
      this.PageRegistration.companyId=this.Company.id,
      listdispensingPages(this.PageRegistration).then((responseData) => {
        if (responseData.code == 100) {
          this.dispensingsum=responseData.data.total;
          console.info("count:"+responseData.data.length);
          responseData.data.rows.forEach((item)=>{
            let datainfo=item.patient.name;
            item.recipelInfoEvtList.forEach((itemevt)=>{
              if(itemevt.recipelInfo.recipelType.value=="recipelType_0" || itemevt.recipelInfo.recipelType.value=="recipelType_1")
              {
                datainfo+=" / " + itemevt.recipelInfo.recipelType.name;
                //  + " : "+ itemevt.recipelDetailEvtList.drugStuffId.name;
                itemevt.recipelDetailEvtList.forEach((itemevt2)=>{
                   datainfo+=" : "+ itemevt2.drugStuffId.name;
                })
              }
            })
            this.$set(item,"displaycontent",datainfo);
            //this.listdispensingcounts.push(datainfo);
          })
          this.listdispensingcounts=responseData.data.rows;
        }
      });
    },

    //待收费
selectPatientchargeList(){
  this.Patientchargesum=0;
  this.PatientchargeList=[];
  this.patientQueryCondition.overlook="0";
this.patientQueryCondition.limit = 10;
      this.patientQueryCondition.companyId = this.Company.id;
      /*待收费*/
      this.isOnlyRead = false;
      this.patientQueryCondition.offset =0;
      this.patientQueryCondition.columnName = "reception_end_date";
      this.patientQueryCondition.order = "desc";
      this.patientQueryCondition.chargeStatus = 0;
      this.patientQueryCondition.updateDate = "2022-06-01 00:00:00";
      this.patientQueryCondition.status = "registrationStatus_1";
      this.patientQueryCondition.patientName=''
        this.patientQueryCondition.patientCode=''
        listdispensingPages(this.patientQueryCondition).then((responseData) => {
        if (responseData.code == 100) {
          this.Patientchargesum=responseData.data.total;
          responseData.data.rows.forEach((item)=>{
            let datainfo=item.patient.name;
            item.recipelInfoEvtList.forEach((itemevt)=>{
                datainfo+=" / " + itemevt.recipelInfo.recipelType.name;
                //  + " : "+ itemevt.recipelDetailEvtList.drugStuffId.name;
                itemevt.recipelDetailEvtList.forEach((itemevt2)=>{
                   datainfo+=" : "+ itemevt2.drugStuffId.name;
                })
            })
            this.$set(item,"displaycontent",datainfo);
            //this.listdispensingcounts.push(datainfo);
          })
          this.PatientchargeList=responseData.data.rows;
        }

       });
},

//待治疗
selectcurePatientList(){
  this.patientcuresum=0;
  this.patientcurecounts=[];
  this.patientcure.overlook="0",
   this.patientcure.limit = 10;
      this.patientcure.companyId = this.Company.id;
      /*待完成*/
      this.isOnlyRead = false;
      this.patientcure.offset =0;
      this.patientcure.columnName = "charge_date";
      this.patientcure.order = "desc";
      this.patientcure.chargeStatus = 1;
      this.patientcure.updateDate = "2022-06-01 00:00:00";
      this.patientcure.status = "registrationStatus_1";
      this.patientcure.cureType=0
      this.patientcure.patientName=''
        this.patientcure.patientCode=''

      listdispensingPages(this.patientcure).then((responseData) => {
        if (responseData.code == 100) {
          this.patientcuresum=responseData.data.total;
          responseData.data.rows.forEach((item)=>{
            let datainfo=item.patient.name;
            item.recipelInfoEvtList.forEach((itemevt)=>{
                datainfo+=" / " + itemevt.recipelInfo.recipelType.name;
                //  + " : "+ itemevt.recipelDetailEvtList.drugStuffId.name;
                itemevt.recipelDetailEvtList.forEach((itemevt2)=>{
                   datainfo+=" : "+ itemevt2.drugStuffId.name;
                })
            })
            this.$set(item,"displaycontent",datainfo);
            //this.listdispensingcounts.push(datainfo);
          })
          this.patientcurecounts=responseData.data.rows;
        }

       })
        .catch((error) => {
          console.log(error);
          this.$message.error(error);
        });
},

//待输液
selectpatientdsylist(){
  this.patientdsylistsums=0;
  this.patientdsylistcounts=[];
  this.patientdsylist.overlook="0",
this.patientdsylist.limit = 10;
      this.patientdsylist.companyId = this.Company.id;
      /*待收费*/
      this.isOnlyRead = false;
      this.patientdsylist.offset =0;
      this.patientList = [];
      this.patientdsylist.columnName = "dispensing_date";
      this.patientdsylist.order = "desc";
      this.patientdsylist.updateDate = "2022-06-01 00:00:00";
      this.patientdsylist.status = "registrationStatus_1";
      this.patientdsylist.infuseType=0;
      this.patientdsylist.patientName='';
      this.patientdsylist.patientCode='';
      listdispensingPages(this.patientdsylist).then((responseData) => {
        if (responseData.code == 100) {
          this.patientdsylistsums=responseData.data.total;
          responseData.data.rows.forEach((item)=>{
            let datainfo=item.patient.name;
            item.recipelInfoEvtList.forEach((itemevt)=>{
                datainfo+=" / " + itemevt.recipelInfo.recipelType.name;
                //  + " : "+ itemevt.recipelDetailEvtList.drugStuffId.name;
                itemevt.recipelDetailEvtList.forEach((itemevt2)=>{
                   datainfo+=" : "+ itemevt2.drugStuffId.name;
                })
            })
            this.$set(item,"displaycontent",datainfo);
            //this.listdispensingcounts.push(datainfo);
          })
          this.patientdsylistcounts=responseData.data.rows;
        }

       })
        .catch((error) => {
          console.log(error);
          this.$message.error(error);
        });
},
//待检验检查
selectpatientdjyjclist(){
  this.jyjclistcounts=[];
  this.jyjctotal=0;
  listInspectionCheckPage(this.searchjyjc).then(responseData => {
        if(responseData.code == 100) {
          console.info("jyjc:"+responseData);
          this.jyjclistcounts=responseData.data.rows;
          this.jyjctotal=responseData.data.total;
        } else {
        }
      }).catch(error => {
        this.outputError(error)
      })
},


//跳转路由
skiptobeseen(itemid,type){
//this.$router.push({path:'/medicalOutpatientRecord',query: {id:itemid}})
switch(type){
  case "djz":
this.$router.push({ path: '/medicalOutpatientRecord', params: { id: itemid }})
break;
case "dfy":
  this.$router.push({ path: '/supplierStock', params: { id: itemid }})
  break;
  case "dsf":
  this.$router.push({ path: '/tollInfo', params: { id: itemid }})
  break;
  case "dzl":
  this.$router.push({ path: '/cureManagement', params: { id: itemid }})
  break;
  case "dsy":
  this.$router.push({ path: '/infusion', params: { id: itemid }})
  break;
  case "djyjc":
  this.$router.push({ path: '/inspectionCheck', params: { id: itemid }})
  break;
}

},

    onCreatePatient(types) {
      this.$refs.workbenchForm.$emit('openAddworkbenchDialog',types);
    },
    //获取Id进行忽略单条数据
    btnoverlook(values,types){
      let strRecipelInfoIds=values;
      updateoverlockids(strRecipelInfoIds).then((responseData) =>{
        this.$message.success(responseData.msg);
        this.typeclickload(types);
      });
    },
//忽略全部
btnoverlookidlist(values){
let idlist=[];
switch(values){
  case "djz":
    this.Totalsums=0;
      this.TobeseenList=[];
      this.SearchPreModel.companyId=this.Company.id,
        this.SearchPreModel.doctorid=this.queueDoctorId || this.UserId,
        this.SearchPreModel.status="registrationStatus_0",
        this.SearchPreModel.overlook="0",
updateoverlockidlist(this.SearchPreModel).then((responseData)=>{
  this.typeclickload(values);
  this.$message.success(responseData.msg);

})
break;
case "dsf":
this.Patientchargesum=0;
  this.PatientchargeList=[];
  this.patientQueryCondition.overlook="0";
this.patientQueryCondition.limit = 10;
      this.patientQueryCondition.companyId = this.Company.id;
      /*待收费*/
      this.isOnlyRead = false;
      this.patientQueryCondition.offset =0;
      this.patientQueryCondition.columnName = "reception_end_date";
      this.patientQueryCondition.order = "desc";
      this.patientQueryCondition.chargeStatus = 0;
      this.patientQueryCondition.updateDate = "2022-06-01 00:00:00";
      this.patientQueryCondition.status = "registrationStatus_1";
      this.patientQueryCondition.patientName=''
        this.patientQueryCondition.patientCode=''
updateoverlockidlist(this.patientQueryCondition).then((responseData)=>{
  this.typeclickload(values);
  this.$message.success(responseData.msg);

})
  break;
  case "dfy":
    this.dispensingsum=0;
  this.listdispensingcounts=[];
 this.PageRegistration.overlook="0",
 this.PageRegistration.columnName="return_date",
 this.PageRegistration.limit=10,
 this.PageRegistration.offset=0,
      this.PageRegistration.companyId=this.Company.id,
updateoverlockidlist(this.PageRegistration).then((responseData)=>{
  this.typeclickload(values);
  this.$message.success(responseData.msg);

})
  break;
  case "dzl":
  this.patientcuresum=0;
  this.patientcurecounts=[];
  this.patientcure.overlook="0",
   this.patientcure.limit = 10;
      this.patientcure.companyId = this.Company.id;
      /*待完成*/
      this.isOnlyRead = false;
      this.patientcure.offset =0;
      this.patientcure.columnName = "charge_date";
      this.patientcure.order = "desc";
      this.patientcure.chargeStatus = 1;
      this.patientcure.updateDate = "2022-06-01 00:00:00";
      this.patientcure.status = "registrationStatus_1";
      this.patientcure.cureType=0
      this.patientcure.patientName=''
        this.patientcure.patientCode=''
updateoverlockidlist(this.patientcure).then((responseData)=>{
  this.typeclickload(values);
  this.$message.success(responseData.msg);

})
  break;
  case "dsy":
  this.patientdsylistsums=0;
  this.patientdsylistcounts=[];
  this.patientdsylist.overlook="0",
this.patientdsylist.limit = 10;
      this.patientdsylist.companyId = this.Company.id;
      /*待收费*/
      this.isOnlyRead = false;
      this.patientdsylist.offset =0;
      this.patientList = [];
      this.patientdsylist.columnName = "dispensing_date";
      this.patientdsylist.order = "desc";
      this.patientdsylist.updateDate = "2022-06-01 00:00:00";
      this.patientdsylist.status = "registrationStatus_1";
      this.patientdsylist.infuseType=0;
      this.patientdsylist.patientName='';
      this.patientdsylist.patientCode='';
updateoverlockidlist(this.patientdsylist).then((responseData)=>{
  this.typeclickload(values);
  this.$message.success(responseData.msg);

})
  break;
  case "djyjc":
    this.searchjyjc.companyId=this.Company.id,
    this.searchjyjc.status="0",
    this.searchjyjc.overlook="0",
updateoverlockidlist(this.searchjyjc).then((responseData)=>{
  this.typeclickload(values);
  this.$message.success(responseData.msg);
})
  break;
};


// updateoverlockidlist

},

loadlist(){
  const loadingInstance = Loading.service({ fullscreen: true });
  // 统一跟踪本页的卡片请求：全部返回后立即关闭全屏遮罩（不再固定等待 2 秒）
  const pending = [];
  const track = (promise) => {
    pending.push(Promise.resolve(promise).catch(() => null));
    return promise;
  };
  let loadingClosed = false;
  const closeLoading = () => {
    if (loadingClosed) return;
    loadingClosed = true;
    loadingInstance.close();
  };
  // this.setLoad()
//待检验检查
 this.jyjclistcounts=[];
  this.jyjctotal=0;
  track(listInspectionCheckPage(this.searchjyjc)).then(responseData => {
        if(responseData.code == 100) {
          console.info("jyjc:"+responseData);
          this.jyjclistcounts=responseData.data.rows;
          this.jyjctotal=responseData.data.total;
        } else {
        }
      }).catch(error => {
        this.outputError(error)
      });

//待输液
this.patientdsylistsums=0;
  this.patientdsylistcounts=[];
  this.patientdsylist.overlook="0",
this.patientdsylist.limit = 10;
      this.patientdsylist.companyId = this.Company.id;
      /*待收费*/
      this.isOnlyRead = false;
      this.patientdsylist.offset =0;
      this.patientList = [];
      this.patientdsylist.columnName = "dispensing_date";
      this.patientdsylist.order = "desc";
      this.patientdsylist.updateDate = "2022-06-01 00:00:00";
      this.patientdsylist.status = "registrationStatus_1";
      this.patientdsylist.infuseType=0;
      this.patientdsylist.patientName='';
      this.patientdsylist.patientCode='';
      track(listdispensingPages(this.patientdsylist)).then((responseData) => {
        if (responseData.code == 100) {
          this.patientdsylistsums=responseData.data.total;
          responseData.data.rows.forEach((item)=>{
            let datainfo=item.patient.name;
            item.recipelInfoEvtList.forEach((itemevt)=>{
                datainfo+=" / " + itemevt.recipelInfo.recipelType.name;
                //  + " : "+ itemevt.recipelDetailEvtList.drugStuffId.name;
                itemevt.recipelDetailEvtList.forEach((itemevt2)=>{
                   datainfo+=" : "+ itemevt2.drugStuffId.name;
                })
            })
            this.$set(item,"displaycontent",datainfo);
            //this.listdispensingcounts.push(datainfo);
          })
          this.patientdsylistcounts=responseData.data.rows;
        }

       })
        .catch((error) => {
          console.log(error);
          this.$message.error(error);
        });
//待治疗
this.patientcuresum=0;
  this.patientcurecounts=[];
  this.patientcure.overlook="0",
   this.patientcure.limit = 10;
      this.patientcure.companyId = this.Company.id;
      /*待完成*/
      this.isOnlyRead = false;
      this.patientcure.offset =0;
      this.patientcure.columnName = "charge_date";
      this.patientcure.order = "desc";
      this.patientcure.chargeStatus = 1;
      this.patientcure.updateDate = "2022-06-01 00:00:00";
      this.patientcure.status = "registrationStatus_1";
      this.patientcure.cureType=0
      this.patientcure.patientName=''
        this.patientcure.patientCode=''

      track(listdispensingPages(this.patientcure)).then((responseData) => {
        if (responseData.code == 100) {
          this.patientcuresum=responseData.data.total;
          responseData.data.rows.forEach((item)=>{
            let datainfo=item.patient.name;
            item.recipelInfoEvtList.forEach((itemevt)=>{
                datainfo+=" / " + itemevt.recipelInfo.recipelType.name;
                //  + " : "+ itemevt.recipelDetailEvtList.drugStuffId.name;
                itemevt.recipelDetailEvtList.forEach((itemevt2)=>{
                   datainfo+=" : "+ itemevt2.drugStuffId.name;
                })
            })
            this.$set(item,"displaycontent",datainfo);
            //this.listdispensingcounts.push(datainfo);
          })
          this.patientcurecounts=responseData.data.rows;
        }

       })
        .catch((error) => {
          console.log(error);
          this.$message.error(error);
        });

//待收费
this.Patientchargesum=0;
  this.PatientchargeList=[];
  this.patientQueryCondition.overlook="0";
this.patientQueryCondition.limit = 10;
      this.patientQueryCondition.companyId = this.Company.id;
      /*待收费*/
      this.isOnlyRead = false;
      this.patientQueryCondition.offset =0;
      this.patientQueryCondition.columnName = "reception_end_date";
      this.patientQueryCondition.order = "desc";
      this.patientQueryCondition.chargeStatus = 0;
      this.patientQueryCondition.updateDate = "2022-06-01 00:00:00";
      this.patientQueryCondition.status = "registrationStatus_1";
      this.patientQueryCondition.patientName=''
        this.patientQueryCondition.patientCode=''
        track(listdispensingPages(this.patientQueryCondition)).then((responseData) => {
        if (responseData.code == 100) {
          this.Patientchargesum=responseData.data.total;
          responseData.data.rows.forEach((item)=>{
            let datainfo=item.patient.name;
            item.recipelInfoEvtList.forEach((itemevt)=>{
                datainfo+=" / " + itemevt.recipelInfo.recipelType.name;
                //  + " : "+ itemevt.recipelDetailEvtList.drugStuffId.name;
                itemevt.recipelDetailEvtList.forEach((itemevt2)=>{
                   datainfo+=" : "+ itemevt2.drugStuffId.name;
                })
            })
            this.$set(item,"displaycontent",datainfo);
            //this.listdispensingcounts.push(datainfo);
          })
          this.PatientchargeList=responseData.data.rows;
        }

       });


//待发药
this.dispensingsum=0;
  this.listdispensingcounts=[];
 this.PageRegistration.overlook="0",
 this.PageRegistration.columnName="return_date",
 this.PageRegistration.limit=10,
 this.PageRegistration.offset=0,
      this.PageRegistration.companyId=this.Company.id,
      track(listdispensingPages(this.PageRegistration)).then((responseData) => {
        if (responseData.code == 100) {
          this.dispensingsum=responseData.data.total;
          console.info("count:"+responseData.data.length);
          responseData.data.rows.forEach((item)=>{
            let datainfo=item.patient.name;
            item.recipelInfoEvtList.forEach((itemevt)=>{
              if(itemevt.recipelInfo.recipelType.value=="recipelType_0" || itemevt.recipelInfo.recipelType.value=="recipelType_1")
              {
                datainfo+=" / " + itemevt.recipelInfo.recipelType.name;
                //  + " : "+ itemevt.recipelDetailEvtList.drugStuffId.name;
                itemevt.recipelDetailEvtList.forEach((itemevt2)=>{
                   datainfo+=" : "+ itemevt2.drugStuffId.name;
                })
              }
            })
            this.$set(item,"displaycontent",datainfo);
            //this.listdispensingcounts.push(datainfo);
          })
          this.listdispensingcounts=responseData.data.rows;
        }
      });


//待就诊
this.Totalsums=0;
      this.TobeseenList=[];
      let params = [
        {
          columnName: "company_id",
          queryType: "=",
          value: this.Company.id,
        },
        {
          columnName: "status",
          queryType: "=",
          value: "",
        },
        {
          columnName: "doctor_id",
          queryType: "=",
          value: this.queueDoctorId || this.UserId,
        },
        {
          columnName: "overlook",
          queryType: "=",
          value: "0",
        },
      ];

      this.SearchPreModel.params = params;
      this.SearchPreModel.params[1].value = "registrationStatus_0";//待就诊
      track(listSchedulesPage(this.SearchPreModel)).then((responseData) => {
        if (responseData.code == 100) {
          this.Totalsums = responseData.data.total;

          if (responseData.data.rows) {
            this.TobeseenList=responseData.data.rows
            responseData.data.rows.forEach((element) => {
              let birthday = element.patientId.birthday;
              if (birthday) {
                const duration = moment.duration(moment().diff(birthday));
                element.patientId.birthdayText = duration.years();
              } else {
                element.patientId.birthdayText = "--";
              }
              // element.formatUpdateDate = moment(element.updateDate).format(
              //   "MM/DD HH:mm"
              // );
            });
          }
          this.PreparePatientList = responseData.data.rows;
        }
      });
      // 全部卡片请求结束即关闭遮罩；异常兜底 15 秒
      Promise.all(pending).then(closeLoading);
      setTimeout(closeLoading, 15000);

// this.$nextTick(() => { // 以服务的方式调用的 Loading 需要异步关闭 loadingInstance.close();
//  });
},
  initReviewList(){
    this.reviewSearch.params.push({
      columnName: 'recipelInfo.company_id',
      queryType: '=',
      value: this.currentUser.company.id
    })
    this.reviewSearch.params.push({
      columnName: 'registration.doctor_id',
      queryType: '=',
      value: this.currentUser.id
    })
    /*this.reviewSearch.params.push({
      columnName: 'review_status',
      queryType: '=',
      value: 1
    })*/
    this.reviewSearch.params.push({
      columnName: 'review_result',
      queryType: '=',
      value: 0
    })
    this.reviewSearch.params.push({
      columnName: 'recipelInfo.not_show',
      queryType: '=',
      value: 1
    })
    listRecipelInfoReviewPage(this.reviewSearch).then(responseData => {
      if(responseData.code == 100) {
        this.reviewTotal = responseData.data.total
        let list = new Array();
        if (responseData.data.rows){
          console.log(responseData.data,"--------------------------")
          responseData.data.rows.forEach(row =>{
            list.push({recipelInfoId:row.recipelInfo.id,content: row.recipelInfo.registration.patientId.name + "/" + row.recipelInfo.recipelType.name + "/" + row.reviewContent})
          })
        }

        this.reviewList = list
      } else {
        this.showMessage(responseData)
      }
      this.resetLoad()
    }).catch(error => {
      this.outputError(error)
    })
  },
    onClearAll(data){
      console.log(data,"onClearAll")
      data.forEach(item => {
        this.updateNotShowById(item.recipelInfoId,"all")
      })
      this.showMessage({type: 'success', msg: '操作成功'})
    },
    onOpenAll(){
      console.log("onOpenAll")
    },
    onClickContent(item){
      console.log(item,"onClickContent")
      this.$router.push({ path: '/recipelInfoReviewResult', params: {}})
    },
    onClickOne(item){
      console.log(item,"onClickOne")
      this.$router.push({ path: '/recipelInfoReviewResult', params: {}})
    },
    onClickTwo(item){
      console.log(item,"onClickTwo")
      this.updateNotShowById(item.recipelInfoId,"single")
    },
    updateNotShowById(recipelInfoId,type){
      updateNotShowById(recipelInfoId).then(responseData =>{
        if (responseData.code = 100) {
          this.initReviewList()
          if ("all" != type) {
            this.showMessage({type: 'success', msg: '操作成功'});
          }
        }
      })
    },
    // ====== 医生叫号 ======
    async loadMyQueue() {
      try {
        const res = await getMyQueue(this.queueDoctorId)
        if (res.code == 100 && res.data) {
          const data = res.data
          const previousDoctorId = this.queueDoctorId
          if (data.doctorId) {
            this.queueDoctorId = data.doctorId
          }
          this.queueDoctorName = data.doctorName || ''
          this.queueCurrentUserIsDoctor = !!data.currentUserIsDoctor
          this.queueDoctors = data.doctors || []
          this.queueCurrent = data.current || null
          this.queueTickets = data.tickets || []
          this.queueWaiting = data.waiting || 0
          this.queueWaitingNos = data.waitingNos || []
          // 管理员进入时后端会自动选一个有队列的医生，此时同步刷新待就诊列表
          if (previousDoctorId !== this.queueDoctorId) {
            this.GetPreparePatientList()
          }
        }
      } catch (e) {
        // 轮询失败静默处理，避免每 5 秒弹一次错误
      }
    },
    onQueueDoctorChange() {
      this.queueCurrent = null
      this.queueTickets = []
      this.queueWaiting = 0
      this.queueWaitingNos = []
      this.loadMyQueue()
      this.GetPreparePatientList()
    },
    async callNextPatient() {
      if (!this.queueDoctorId) {
        await this.loadMyQueue()
      }
      if (!this.queueDoctorId) {
        this.$message.warning('请选择医生后再叫号')
        return
      }
      try {
        const res = await callNext(this.queueDoctorId)
        if (res.code == 100) {
          const data = res.data || {}
          if (data.empty) {
            this.$message.warning('当前暂无待叫号患者，大屏已同步')
          } else if (data.current) {
            this.$message.success('正在叫号：' + data.current.ticketNo + ' ' + data.current.patientName)
          }
          this.loadMyQueue()
          this.GetPreparePatientList()
        } else {
          this.showMessage(res)
        }
      } catch (e) {
        this.outputError(e)
      }
    },
    async callPatient(item) {
      if (!item || !item.id) {
        return
      }
      try {
        const res = await callRegistration(item.id, this.queueDoctorId)
        if (res.code == 100) {
          this.$message.success('已叫号')
          this.loadMyQueue()
        } else {
          this.showMessage(res)
        }
      } catch (e) {
        this.outputError(e)
      }
    },
    async recallCurrent() {
      if (!this.queueCurrent || !this.queueCurrent.ticketId) {
        return
      }
      try {
        const res = await recallTicket(this.queueCurrent.ticketId)
        if (res.code == 100) {
          this.$message.success('已重呼')
          this.loadMyQueue()
        } else {
          this.showMessage(res)
        }
      } catch (e) {
        this.outputError(e)
      }
    },
    async passCurrent() {
      if (!this.queueCurrent || !this.queueCurrent.ticketId) {
        return
      }
      try {
        await this.$confirm('确认将该患者标记为过号吗？', '提示', {type: 'warning'})
      } catch (e) {
        return
      }
      try {
        const res = await passTicket(this.queueCurrent.ticketId)
        if (res.code == 100) {
          this.$message.success('已过号，大屏已同步')
          this.loadMyQueue()
          this.GetPreparePatientList()
        } else {
          this.showMessage(res)
        }
      } catch (e) {
        this.outputError(e)
      }
    }
},

  computed: {
    Company() {
      let company = JSON.parse(sessionStorage.getItem("currentUser")).company;
      return {
        id: company.id,
        label: company.label,
        name: company.name,
      };
    },
    UserId() {
      return JSON.parse(sessionStorage.getItem("currentUser")).id;
    },
    // 挂号id -> 排队号，用于待就诊列表展示
    queueMap() {
      const map = {}
      const tickets = this.queueTickets || []
      for (let i = 0; i < tickets.length; i++) {
        const ticket = tickets[i] || {}
        if (ticket.registrationId) {
          map[ticket.registrationId] = ticket.ticketNo
        }
      }
      return map
    },
  },
  mounted(){
    //   this.GetPreparePatientList();
    //   this.selectPatientchargeList();
    //   this.GetDispensingTable();
    //   this.selectcurePatientList();
    //   this.selectpatientdsylist();
    // this.selectpatientdjyjclist();
    this.loadlist();
    this.initReviewList();
    this.loadMyQueue();
    this.queueTimer = setInterval(this.loadMyQueue, 5000);
  },
  beforeDestroy() {
    if (this.queueTimer) {
      clearInterval(this.queueTimer);
      this.queueTimer = null;
    }
  },
}
</script>

<style lang="scss">
.rowcrad .el-card{
  height: 160px;
}
.el-col{
  margin-top: 10px;
}
</style>

<style>
.queue-strip-row {
  margin-top: 10px;
}
.queue-strip {
  display: flex;
  align-items: center;
  padding: 10px 16px;
  border-radius: 6px;
  background: #fff;
  border: 1px solid #ebeef5;
  font-size: 14px;
  color: #606266;
}
.queue-strip.is-calling {
  border-color: #409eff;
  background: #ecf5ff;
}
.queue-doctor-select {
  width: 170px;
  margin-right: 12px;
}
.queue-strip-title {
  font-weight: 600;
  color: #303133;
  margin-right: 12px;
}
.queue-current b {
  color: #409eff;
  font-size: 20px;
  font-family: Menlo, Consolas, monospace;
  margin: 0 4px;
}
.queue-waiting {
  margin-left: 16px;
  color: #909399;
}
.queue-waiting-nos {
  color: #606266;
}
.queue-actions {
  margin-left: auto;
}
.queue-no {
  display: inline-block;
  min-width: 36px;
  margin-right: 6px;
  padding: 0 6px;
  border-radius: 10px;
  background: #409eff;
  color: #fff;
  font-size: 12px;
  text-align: center;
  line-height: 18px;
  font-family: Menlo, Consolas, monospace;
}

.el-col {
    border-radius: 4px;
  }

  .grid-content {
    border-radius: 4px;
    min-height: 36px;
  }

  .card-header {
    display: flex;
    justify-content: space-between;
    align-items: center;

  }
  .el-card__header{
    padding: 8px;
  }

  .el-card__body{
    height: auto;
    padding: 0 10px 0 10px;
  }

  .text {
    padding: 10px 0 0 0;
    font-size: 14px;
    width: 100%;
  text-align: left;
  clear:both;
  }

  .cartitle{
    font-weight:bold;
    color: #018cb7;
  }

  .cara1{
  display:inline-block;

  text-align: left;
  width: calc(100% - 90px);
  overflow:hidden;
  word-break:keep-all;
  white-space:nowrap;
  text-overflow:ellipsis;
  text-decoration:none;
  color:#333;
  clear:both;
  }

  .cara1:hover{
    color:#018cb7;
    cursor: pointer;
  }

  .cara2{
  display:inline;
  float: right;

  clear:both;
  }
  .cara2 a{
    text-decoration:none;
  color:#333;
  }
  .cara2 a:hover{
    color:#018cb7;
    cursor: pointer;
  }

  .badgeitem{
    height: auto;
    line-height:0%;
  }
</style>





