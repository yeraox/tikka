package com.tikka.account;

import java.nio.charset.StandardCharsets;
import java.util.List;

import com.tikka.ApiException;
import com.tikka.ReadableText;
import com.tikka.account.AuthController.AccountView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** What each person can change of their own account. The e-mail cannot: nothing would prove that the new one is theirs. */
@RestController
@RequestMapping("/api/auth")
class ProfileController {

	record ProfileRequest(@Size(max = 60) @Pattern(regexp = ReadableText.LINE + "|\\s*") String displayName) {
	}

	record PasswordRequest(@NotBlank String current, @NotBlank @Size(min = 8, max = 64) String next) {
	}

	private final AccountRepository accounts;

	private final JdbcClient jdbc;

	private final PasswordEncoder passwords;

	private final FindByIndexNameSessionRepository<?> sessions;

	ProfileController(AccountRepository accounts, JdbcClient jdbc, PasswordEncoder passwords, FindByIndexNameSessionRepository<?> sessions) {
		this.accounts = accounts;
		this.jdbc = jdbc;
		this.passwords = passwords;
		this.sessions = sessions;
	}

	/** An empty name removes it. */
	@PutMapping("/me")
	AccountView change(@AuthenticationPrincipal AccountPrincipal me, @Valid @RequestBody ProfileRequest request) {
		String name = request.displayName() == null || request.displayName().isBlank() ? null : request.displayName().strip();
		jdbc.sql("UPDATE account SET display_name = ? WHERE id = ?").params(name, me.id()).update();
		return AccountView.of(accounts.findById(me.id()).orElseThrow());
	}

	/** Whoever had the old password is out: every other session of the account is closed. */
	@PostMapping("/password")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void changePassword(@AuthenticationPrincipal AccountPrincipal me, @Valid @RequestBody PasswordRequest request, HttpServletRequest http) {
		if (request.next().getBytes(StandardCharsets.UTF_8).length > AuthController.LONGEST_HASHED) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "fields", List.of("next"));
		}
		Account account = accounts.findById(me.id()).orElseThrow();
		if (!passwords.matches(request.current(), account.getPasswordHash())) {
			throw new ApiException(HttpStatus.CONFLICT, "WRONG_PASSWORD");
		}
		jdbc.sql("UPDATE account SET password_hash = ? WHERE id = ?").params(passwords.encode(request.next()), me.id()).update();
		String current = http.getSession().getId();
		sessions.findByPrincipalName(account.getEmail()).keySet().stream().filter(id -> !id.equals(current)).forEach(sessions::deleteById);
	}

}
