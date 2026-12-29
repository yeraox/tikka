package com.tikka.account;

import java.nio.charset.StandardCharsets;
import java.util.List;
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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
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

	/** Bytes that BCrypt takes: with accents or emoji, 64 characters can be more. */
	static final int LONGEST_HASHED = 72;

	private final AccountRepository accounts;

	private final PasswordEncoder passwordEncoder;

	private final AuthenticationManager authenticationManager;

	private final SecurityContextRepository securityContextRepository;

	private final UserDetailsService userDetails;

	private final JdbcClient jdbc;

	AuthController(AccountRepository accounts, PasswordEncoder passwordEncoder,
			AuthenticationManager authenticationManager, SecurityContextRepository securityContextRepository,
			UserDetailsService userDetails, JdbcClient jdbc) {
		this.jdbc = jdbc;
		this.accounts = accounts;
		this.passwordEncoder = passwordEncoder;
		this.authenticationManager = authenticationManager;
		this.securityContextRepository = securityContextRepository;
		this.userDetails = userDetails;
	}

	record LoginRequest(@NotBlank String email, @NotBlank String password) {
	}

	record RegisterRequest(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(min = 8, max = 64) String password) {
	}

	record AccountView(Long id, String email, String role, String displayName) {

		static AccountView of(Account account) {
			return new AccountView(account.getId(), account.getEmail(), account.getRole(), account.getDisplayName());
		}

	}

	@PostMapping("/register")
	@ResponseStatus(HttpStatus.CREATED)
	AccountView register(@Valid @RequestBody RegisterRequest request) {
		if (request.password().getBytes(StandardCharsets.UTF_8).length > LONGEST_HASHED) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "fields", List.of("password"));
		}
		String email = request.email().trim().toLowerCase(Locale.ROOT);
		Account account;
		try {
			account = accounts.save(new Account(email, passwordEncoder.encode(request.password()), "BUYER"));
		}
		catch (DataIntegrityViolationException e) {
			throw new ApiException(HttpStatus.CONFLICT, "EMAIL_ALREADY_REGISTERED");
		}
		return AccountView.of(account);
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
	AccountView me(Authentication authentication, HttpServletRequest request, HttpServletResponse response) {
		AccountView account = view(authentication);
		boolean sameRole = authentication.getAuthorities().stream().anyMatch(role -> role.getAuthority().equals("ROLE_" + account.role()));
		if (!sameRole) {
			// An administrator changed the role with the session open: the session follows, without signing in again.
			UserDetails current = userDetails.loadUserByUsername(account.email());
			SecurityContext context = SecurityContextHolder.createEmptyContext();
			context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(current, null, current.getAuthorities()));
			securityContextRepository.saveContext(context, request, response);
		}
		return account;
	}

	/** At most once a minute: the web asks who is signed in on every page load. */
	private void seen(long account) {
		jdbc.sql("UPDATE account SET last_seen_at = now() WHERE id = ? AND (last_seen_at IS NULL OR last_seen_at < now() - interval '1 minute')")
				.param(account).update();
	}

	private AccountView view(Authentication authentication) {
		Account account = accounts.findByEmail(authentication.getName()).orElseThrow();
		seen(account.getId());
		return AccountView.of(account);
	}

}
