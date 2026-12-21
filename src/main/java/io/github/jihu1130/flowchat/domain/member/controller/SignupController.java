package io.github.jihu1130.flowchat.domain.member.controller;

import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

@Controller
@RequiredArgsConstructor
public class SignupController {

    private final MemberService memberService;

    /** 가입 화면 (templates/signup.html) */
    @GetMapping("/signup")
    public String signupForm() {
        return "signup";
    }

    @PostMapping("/signup")
    public String signup(@Valid @ModelAttribute SignupRequest request,
                         BindingResult bindingResult,
                         Model model) {
        // 1) 입력값 검증 실패 → 첫 번째 오류 메시지와 함께 가입 화면 다시 보여주기
        if (bindingResult.hasErrors()) {
            model.addAttribute("error", bindingResult.getAllErrors().get(0).getDefaultMessage());
            return "signup";
        }

        // 2) 가입 시도 (아이디 중복이면 예외)
        try {
            memberService.signup(request);
        } catch (IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
            return "signup";
        }

        // 3) 성공 → 로그인 화면에 "가입 완료" 문구 표시
        return "redirect:/login?signup";
    }
}
