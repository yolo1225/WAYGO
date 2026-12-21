package com.waygo.identity.dto.request;

import com.waygo.identity.validation.CredentialLimits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CredentialsRequest(
    @Email @NotBlank @Size(max = CredentialLimits.EMAIL_MAXIMUM_LENGTH) String email,
    @NotBlank
        @Size(
            min = CredentialLimits.PASSWORD_MINIMUM_BYTES,
            max = CredentialLimits.PASSWORD_MAXIMUM_BYTES)
        String password) {}
