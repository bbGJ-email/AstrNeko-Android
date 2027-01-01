<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { useI18n } from '@/i18n/composables';
import { authApi } from '@/api/v1';
import { useAuthStore } from '@/stores/auth';

// The packaged first-run credential is single-use. After login the operator
// lands in the normal console shell and finishes rotation in this modal.
const authStore = useAuthStore();
const { t } = useI18n();
const currentPassword = ref('');
const newUsername = ref('');
const newPassword = ref('');
const confirmPassword = ref('');
const submitting = ref(false);
const error = ref('');
const success = ref(false);
const visible = computed(() => authStore.has_token() && authStore.credentialChangeRequired);
let logoutTimer: ReturnType<typeof setTimeout> | undefined;

function resetForm() {
  currentPassword.value = '';
  newUsername.value = '';
  newPassword.value = '';
  confirmPassword.value = '';
  error.value = '';
  submitting.value = false;
}

watch(visible, (open) => {
  if (open) resetForm();
});

onMounted(async () => {
  if (authStore.has_token()) {
    await authStore.refreshCredentialChangeStatus();
  }
});

async function submit() {
  if (submitting.value || !visible.value) return;
  error.value = '';
  const current = currentPassword.value;
  const username = newUsername.value.trim();
  const password = newPassword.value;
  if (!current) {
    error.value = t('core.common.credentialChange.errors.currentPasswordRequired');
    return;
  }
  if (username.length < 3) {
    error.value = t('core.common.credentialChange.errors.usernameMinLength');
    return;
  }
  if (username === '123456') {
    error.value = t('core.common.credentialChange.errors.usernameNotInitial');
    return;
  }
  if (password.length < 8 || !/[A-Z]/.test(password) || !/[a-z]/.test(password) || !/\d/.test(password)) {
    error.value = t('core.common.credentialChange.errors.passwordNotStrong');
    return;
  }
  if (password !== confirmPassword.value) {
    error.value = t('core.common.credentialChange.errors.passwordMismatch');
    return;
  }
  if (password === current || password === '123456') {
    error.value = t('core.common.credentialChange.errors.passwordNotInitial');
    return;
  }
  submitting.value = true;
  try {
    const res = await authApi.updateAccount({
      password: current,
      new_username: username,
      new_password: password,
      confirm_password: password,
    });
    if (res.data.status === 'error') {
      error.value = res.data.message || t('core.common.credentialChange.errors.updateFailed');
      return;
    }
    success.value = true;
    authStore.credentialChangeRequired = false;
    localStorage.removeItem('change_pwd_hint');
    localStorage.removeItem('md5_pwd_hint');
    localStorage.removeItem('password_upgrade_required');
    logoutTimer = setTimeout(() => authStore.logout(), 1600);
  } catch (err: any) {
    error.value = err?.response?.data?.message || err?.message || t('core.common.credentialChange.errors.updateFailed');
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <v-dialog
    :model-value="visible"
    persistent
    :max-width="$vuetify.display.xs ? '92%' : '500'"
    class="credential-change-dialog"
  >
    <v-card class="credential-dialog-card">
      <div class="credential-dialog-head">
        <span class="credential-brand-mark">N</span>
        <div>
          <h2 class="credential-dialog-title">{{ t('core.common.credentialChange.title') }}</h2>
          <p class="credential-dialog-subtitle">{{ t('core.common.credentialChange.subtitle') }}</p>
        </div>
      </div>
      <div class="credential-dialog-body">
        <div class="credential-dialog-note">{{ t('core.common.credentialChange.notice') }}</div>
        <div v-if="success" class="credential-dialog-success">{{ t('core.common.credentialChange.success') }}</div>
        <div v-if="error" class="credential-dialog-error">{{ error }}</div>
        <form v-if="!success" @submit.prevent="submit">
          <v-text-field
            v-model="currentPassword"
            type="password"
            autocomplete="current-password"
            :label="t('core.common.credentialChange.currentPassword')"
            variant="outlined"
            density="comfortable"
            prepend-inner-icon="mdi-lock-outline"
            :disabled="submitting"
          />
          <v-text-field
            v-model="newUsername"
            autocomplete="username"
            :label="t('core.common.credentialChange.newUsername')"
            variant="outlined"
            density="comfortable"
            prepend-inner-icon="mdi-account-outline"
            :disabled="submitting"
          />
          <v-text-field
            v-model="newPassword"
            type="password"
            autocomplete="new-password"
            :label="t('core.common.credentialChange.newPassword')"
            :hint="t('core.common.credentialChange.passwordHint')"
            persistent-hint
            variant="outlined"
            density="comfortable"
            prepend-inner-icon="mdi-lock-plus-outline"
            :disabled="submitting"
          />
          <v-text-field
            v-model="confirmPassword"
            type="password"
            autocomplete="new-password"
            :label="t('core.common.credentialChange.confirmPassword')"
            variant="outlined"
            density="comfortable"
            prepend-inner-icon="mdi-lock-check-outline"
            :disabled="submitting"
            class="mt-3"
          />
          <v-btn
            type="submit"
            color="primary"
            variant="flat"
            block
            size="large"
            class="credential-dialog-submit"
            :loading="submitting"
            :disabled="!currentPassword || !newUsername || !newPassword || !confirmPassword"
          >
            {{ t('core.common.credentialChange.submit') }}
          </v-btn>
        </form>
      </div>
    </v-card>
  </v-dialog>
</template>

<style scoped lang="scss">
.credential-dialog-card {
  border-radius: 16px !important;
  overflow: hidden;
}

.credential-dialog-head {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 20px 22px 14px;
}

.credential-brand-mark {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  flex: 0 0 auto;
  border-radius: 10px;
  background: rgb(var(--v-theme-primary));
  color: rgb(var(--v-theme-on-primary));
  font-weight: 600;
}

.credential-dialog-title {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  line-height: 1.4;
}

.credential-dialog-subtitle {
  margin: 3px 0 0;
  color: rgba(var(--v-theme-on-surface), 0.62);
  font-size: 13px;
  line-height: 1.55;
}

.credential-dialog-body {
  padding: 2px 22px 22px;
}

.credential-dialog-note {
  margin-bottom: 14px;
  padding: 10px 12px;
  border-radius: 10px;
  background: rgba(var(--v-theme-primary), 0.08);
  color: rgb(var(--v-theme-primary));
  font-size: 12px;
  line-height: 1.6;
}

.credential-dialog-success,
.credential-dialog-error {
  margin-bottom: 12px;
  padding: 9px 12px;
  border-radius: 10px;
  font-size: 13px;
}

.credential-dialog-success {
  background: rgba(var(--v-theme-success), 0.12);
  color: rgb(var(--v-theme-success));
}

.credential-dialog-error {
  background: rgba(var(--v-theme-error), 0.1);
  color: rgb(var(--v-theme-error));
}

.credential-dialog-submit {
  margin-top: 8px;
}
</style>
