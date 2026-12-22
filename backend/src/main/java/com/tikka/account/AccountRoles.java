package com.tikka.account;

import java.util.Locale;

import com.tikka.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** What other modules may do with roles. */
@Component
public class AccountRoles {

	/** The account after the change. */
	public record Granted(long id, String email, String role) {
	}

	private final AccountRepository accounts;

	AccountRoles(AccountRepository accounts) {
		this.accounts = accounts;
	}

	/** A buyer becomes an organizer; an organizer stays one. 404 if there is no such account, 409 for an administrator. */
	@Transactional
	public Granted grantOrganizer(String email) {
		Account account = accounts.findByEmail(email.trim().toLowerCase(Locale.ROOT))
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND"));
		if ("ADMIN".equals(account.getRole())) {
			throw new ApiException(HttpStatus.CONFLICT, "CANNOT_CHANGE_ADMIN");
		}
		account.setRole("ORGANIZER");
		return new Granted(account.getId(), account.getEmail(), account.getRole());
	}

}
