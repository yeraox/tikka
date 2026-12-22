package com.tikka.payment;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Where the payment processor reports what happened to a charge. Authenticated by signature, not by session. */
@RestController
@RequestMapping("/api/webhooks")
class WebhookController {

	private final WebhookProcessor processor;

	WebhookController(WebhookProcessor processor) {
		this.processor = processor;
	}

	@PostMapping("/payments")
	void payments(@RequestBody String body, @RequestHeader(name = "X-Signature", required = false) String signature) {
		processor.process(body, signature);
	}

}
