package com.tikka.account;

import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import com.tikka.ApiException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
class AuthController {

	private final AccountRepository accounts;

	private final PasswordEncoder passwordEncoder;

	private final AuthenticationManager authenticationManager;

	private final SecurityContextRepository securityContextRepository;

	AuthController(AccountRepository accounts, PasswordEncoder passwordEncoder,
			AuthenticationManager authenticationManager, SecurityContextRepository securityContextRepository) {
		this.accounts = accounts;
		this.passwordEncoder = passwordEncoder;
		this.authenticationManager = authenticationManager;
		this.securityContextRepository = securityContextRepository;
	}

	record LoginRequest(@NotBlank String email, @NotBlank String password) {
	}

	record RegisterRequest(@NotBlank @Email String email, @NotBlank @Size(min = 8, max = 64) String password) {
	}

	record AccountView(Long id, String email, String role) {
	}

	@PostMapping("/register")
	@ResponseStatus(HttpStatus.CREATED)
	AccountView register(@Valid @RequestBody RegisterRequest request) {
		String email = request.email().trim().toLowerCase(Locale.ROOT);
		Account account;
		try {
			account = accounts.save(new Account(email, passwordEncoder.encode(request.password()), "BUYER"));
		}
		catch (DataIntegrityViolationException e) {
			throw new ApiException(HttpStatus.CONFLICT, "EMAIL_ALREADY_REGISTERED");
		}
		return new AccountView(account.getId(), account.getEmail(), account.getRole());
	}

	@PostMapping("/login")
	AccountView login(@Valid @RequestBody LoginRequest login, HttpServletRequest request, HttpServletResponse response) {
		Authentication authentication;
		try {
			authentication = authenticationManager.authenticate(UsernamePasswordAuthenticationToken
					.unauthenticated(login.email().trim().toLowerCase(Locale.ROOT), login.password()));
		}
		catch (AuthenticationException e) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");
		}
		if (request.getSession(false) != null) {
			request.changeSessionId();
		}
		SecurityContext context = SecurityContextHolder.createEmptyContext();
		context.setAuthentication(authentication);
		SecurityContextHolder.setContext(context);
		securityContextRepository.saveContext(context, request, response);
		return view(authentication);
	}

	@GetMapping("/me")
	AccountView me(Authentication authentication) {
		return view(authentication);
	}

	private AccountView view(Authentication authentication) {
		Account account = accounts.findByEmail(authentication.getName()).orElseThrow();
		return new AccountView(account.getId(), account.getEmail(), account.getRole());
	}

}
