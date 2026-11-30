package com.fuwuwaibao.webcontroller;

import com.fuwuwaibao.entity.*;
import com.fuwuwaibao.service.ModelService;
import com.fuwuwaibao.service.MovieService;
import com.fuwuwaibao.service.StudentService;
import com.fuwuwaibao.service.TicketAccessTokens;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
public class WebController {
    private static final Logger log = LoggerFactory.getLogger(WebController.class);
    private final TicketAccessTokens ticketTokens;

    public WebController(TicketAccessTokens ticketTokens) {
        this.ticketTokens = ticketTokens;
    }

    @Autowired
    private StudentService studentService;
    @Autowired
    private ModelService modelService;
    @Autowired
    private MovieService movieService;


    public record LoginResponse(int id, int type, String username, String telephone, String user, String accessToken) {}

    @PostMapping("check_login")
    public ResponseEntity<?> checkLogin(@RequestParam String telephone, @RequestParam String password, @RequestParam int type) {
        if (type < 1 || type > 3) {
            return ResponseEntity.badRequest().body(Map.of("message", "角色不正确"));
        }
        StudentInfo account = studentService.checkLogin(telephone, password, type);
        if (account == null) {
            log.warn("login_rejected accountType={}", type);
            return ResponseEntity.status(401).body(Map.of("message", "账号、密码或角色不正确"));
        }
        String accessToken = ticketTokens.issue(new TicketAccessTokens.Account(account.getId(), type));
        log.info("login_succeeded accountId={} accountType={}", account.getId(), type);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
                new LoginResponse(account.getId(), type, account.getUsername(), account.getTelephone(), account.getUser(), accessToken));
    }
    @RequestMapping("chaxun")
    public List<StudentInfo> check(){
        return studentService.check();
    }
    @RequestMapping("chaxun1")
    public List<StudentInfo> check1(HttpServletRequest request){
        int id= Integer.parseInt(request.getParameter("id"));

        return studentService.check1(id);
    }
    @RequestMapping("chaxun2")
    public List<MemberInfo> check2(HttpServletRequest request){
        int id= Integer.parseInt(request.getParameter("id"));
        return studentService.check2(id);
    }
    @RequestMapping("chaxun3")
    public List<AdminInfo> check3(HttpServletRequest request){
        int id= Integer.parseInt(request.getParameter("id"));

        return studentService.check3(id);
    }
    @RequestMapping("chaxun4")
    public List<StudentInfo> check4(HttpServletRequest request){
        int id= Integer.parseInt(request.getParameter("id"));
        int type= Integer.parseInt(request.getParameter("type"));
        return studentService.check4(id,type);
    }
    @RequestMapping("check_Register")
    public int check_Register(HttpServletRequest request) {
        //request是获取上一个网页里面form表单里面的input类型的name的值。
        String trName=request.getParameter("trName");
        String telephone = request.getParameter("telephone");
        String password = request.getParameter("password");
        int type = Integer.parseInt(request.getParameter("type"));
        System.out.println(type);
        if (type==1) {

            int flag=0;
            flag = studentService.check_Register(trName,telephone, password, type);
            return flag;
        }else if (type==2){

            int flag=0;
            flag = studentService.check_Register(trName,telephone, password, type);
            return flag;
        }else{

            int flag=0;
            flag = studentService.check_Register(trName,telephone, password, type);
            return flag;
        }

    }

    @RequestMapping("model_login")
    public Object modelLogin(HttpServletRequest request){
        int id= Integer.parseInt(request.getParameter("id"));
        HttpSession session = request.getSession();
        ModelInfo modelInfo = null;
        modelInfo = modelService.modelLogin(id);
        return modelInfo;

    }
    @RequestMapping("movie_login")
    public MovieInfo movieLogin(HttpServletRequest request){
        String id= request.getParameter("movieid");
        System.out.println(id);
        HttpSession session = request.getSession();
        MovieInfo movieInfo = null;
        movieInfo = movieService.movieLogin(id);
        System.out.println(movieInfo);
        return movieInfo;

    }
}
