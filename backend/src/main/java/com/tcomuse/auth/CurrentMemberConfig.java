package com.tcomuse.auth;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.util.List;
import java.util.Optional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.MethodParameter;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 컨트롤러의 {@link CurrentMember} 자리에 요청한 사람을 넣는다. */
@Configuration
class CurrentMemberConfig implements WebMvcConfigurer {

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new CurrentMemberResolver());
    }

    private static class CurrentMemberResolver implements HandlerMethodArgumentResolver {

        @Override
        public boolean supportsParameter(MethodParameter parameter) {
            return parameter.nestedIfOptional().getNestedParameterType() == CurrentMember.class;
        }

        @Override
        public Object resolveArgument(
                MethodParameter parameter,
                ModelAndViewContainer container,
                NativeWebRequest request,
                WebDataBinderFactory binder) {
            Optional<CurrentMember> member = find(request);
            if (parameter.isOptional()) {
                return member;
            }
            return member.orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
        }

        private static Optional<CurrentMember> find(NativeWebRequest request) {
            return request.getUserPrincipal() instanceof Authentication login
                            && login.getPrincipal() instanceof LoginMember member
                    ? Optional.of(member.toCurrentMember())
                    : Optional.empty();
        }
    }
}
