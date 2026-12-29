package com.tikka.account;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.function.LongPredicate;

import com.tikka.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** What other modules may do with roles. */
@Component
public class AccountRoles {

	/** The account after the change. */
	public record Granted(long id, String email, String role) {
	}

	private final AccountRepository accounts;

	private final JdbcClient jdbc;

	AccountRoles(AccountRepository accounts, JdbcClient jdbc) {
		this.jdbc = jdbc;
		this.accounts = accounts;
	}

	/** {@code lastSeenAt} is null if they have not come back since it is recorded. */
	public record Organizer(long id, String email, String displayName, Instant lastSeenAt) {
	}

	public List<Organizer> organizers() {
		return jdbc.sql("SELECT id, email, display_name, last_seen_at FROM account WHERE role = 'ORGANIZER' ORDER BY email")
				.query((rs, i) -> new Organizer(rs.getLong(1), rs.getString(2), rs.getString(3),
						rs.getTimestamp(4) == null ? null : rs.getTimestamp(4).toInstant()))
				.list();
	}

	/**
	 * A buyer becomes an organizer; an organizer stays one. 404 if there is no such account, 409 for an administrator
	 * and for a buyer who has bought something: organizers cannot see tickets.
	 */
	@Transactional
	public Granted grantOrganizer(String email, LongPredicate hasPurchases) {
		Account account = accounts.findByEmail(email.trim().toLowerCase(Locale.ROOT))
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND"));
		if ("ADMIN".equals(account.getRole())) {
			throw new ApiException(HttpStatus.CONFLICT, "CANNOT_CHANGE_ADMIN");
		}
		if ("BUYER".equals(account.getRole()) && hasPurchases.test(account.getId())) {
			throw new ApiException(HttpStatus.CONFLICT, "ACCOUNT_HAS_PURCHASES");
		}
		account.setRole("ORGANIZER");
		return new Granted(account.getId(), account.getEmail(), account.getRole());
	}

}
