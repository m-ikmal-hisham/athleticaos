import { useState } from 'react';
import { useNavigate, Link } from 'react-router-dom';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { useTranslation } from 'react-i18next';

import { Button } from '@/components/Button';
import { Input } from '@/components/Input';
import { authApi } from '@/api/auth.api';
import { SocialButtons } from '@/components/SocialButtons';
import { useEffectiveTheme } from '@/hooks/useEffectiveTheme';

const registerSchema = z.object({
    firstName: z.string().min(2, 'First name must be at least 2 characters'),
    lastName: z.string().min(2, 'Last name must be at least 2 characters'),
    email: z.string().email('Invalid email address'),
    password: z.string().min(6, 'Password must be at least 6 characters'),
    confirmPassword: z.string(),
}).refine((data) => data.password === data.confirmPassword, {
    message: "Passwords don't match",
    path: ['confirmPassword'],
});

type RegisterFormData = z.infer<typeof registerSchema>;

export const Signup = () => {
    const { t } = useTranslation('auth');
    const navigate = useNavigate();
    const [error, setError] = useState<string>('');
    const [isLoading, setIsLoading] = useState(false);

    const {
        register,
        handleSubmit,
        formState: { errors },
    } = useForm<RegisterFormData>({
        resolver: zodResolver(registerSchema),
    });

    const onSubmit = async (data: RegisterFormData) => {
        try {
            setIsLoading(true);
            setError('');

            await authApi.register({
                firstName: data.firstName,
                lastName: data.lastName,
                email: data.email,
                password: data.password,
                roles: ['ROLE_USER'],
            });

            // Redirect to login page
            navigate('/login', {
                state: { message: 'Registration successful! Please sign in.' }
            });
        } catch (err: unknown) {
            const message = err instanceof Error ? err.message : 'Registration failed. Please try again.';
            setError(message);
        } finally {
            setIsLoading(false);
        }
    };


    const effectiveTheme = useEffectiveTheme();
    const logoSrc = effectiveTheme === 'dark' ? '/athleticaos-logo-dark-x2.png' : '/athleticaos-logo-primary-x2.png';

    return (
        <div className="min-h-screen w-full flex">
            {/* Left Side - Form */}
            <div className="flex-1 flex items-center justify-center p-8 lg:p-12 xl:p-24 relative z-10 transition-all duration-300">
                <div className="w-full max-w-sm space-y-6">
                    {/* Header Section - Side by Side Centered */}
                    <div className="flex flex-row items-center justify-center gap-5">
                        <img
                            src={logoSrc}
                            alt="AthleticaOS"
                            className="h-16 w-auto object-contain shrink-0"
                        />
                        <div className="flex flex-col items-start text-left">
                            <h2 className="text-2xl font-bold tracking-tight text-gray-900 dark:text-white leading-none">
                                {t('signup.title')}
                            </h2>
                            <p className="mt-1.5 text-xs text-gray-500 dark:text-gray-400 font-medium">
                                {t('signup.subtitle')}
                            </p>
                        </div>
                    </div>

                    {/* Social Login Section */}
                    <div className="mt-6">
                        <SocialButtons />
                    </div>

                    {/* Lines either side of the label (no fill), so the brand background shows through */}
                    <div className="my-6 flex items-center gap-3 text-xs uppercase">
                        <span className="flex-1 border-t border-gray-200 dark:border-gray-800" />
                        <span className="text-gray-500 dark:text-gray-400">{t('signup.orRegisterWithEmail')}</span>
                        <span className="flex-1 border-t border-gray-200 dark:border-gray-800" />
                    </div>

                    <form onSubmit={handleSubmit(onSubmit)} className="space-y-4">
                        {error && (
                            <div className="p-3 rounded-lg bg-red-50 text-red-600 text-sm border border-red-100 dark:bg-red-900/10 dark:text-red-400 dark:border-red-900/20">
                                {error}
                            </div>
                        )}

                        <div className="grid grid-cols-2 gap-4">
                            <Input
                                placeholder={t('signup.firstNamePlaceholder')}
                                error={errors.firstName?.message}
                                {...register('firstName')}
                                className="bg-gray-50 dark:bg-gray-900 border-gray-200 dark:border-gray-800 text-gray-900 dark:text-white placeholder:text-gray-400 dark:placeholder:text-gray-500 focus:bg-white dark:focus:bg-gray-900 focus:border-navy focus:ring-navy dark:focus:border-navy-tint dark:focus:ring-navy-tint rounded-lg p-3"
                                disabled={true}
                            />

                            <Input
                                placeholder={t('signup.lastNamePlaceholder')}
                                error={errors.lastName?.message}
                                {...register('lastName')}
                                className="bg-gray-50 dark:bg-gray-900 border-gray-200 dark:border-gray-800 text-gray-900 dark:text-white placeholder:text-gray-400 dark:placeholder:text-gray-500 focus:bg-white dark:focus:bg-gray-900 focus:border-navy focus:ring-navy dark:focus:border-navy-tint dark:focus:ring-navy-tint rounded-lg p-3"
                                disabled={true}
                            />
                        </div>

                        <Input
                            type="email"
                            autoComplete="email"
                            placeholder={t('signup.emailPlaceholder')}
                            error={errors.email?.message}
                            {...register('email')}
                            className="bg-gray-50 dark:bg-gray-900 border-gray-200 dark:border-gray-800 text-gray-900 dark:text-white placeholder:text-gray-400 dark:placeholder:text-gray-500 focus:bg-white dark:focus:bg-gray-900 focus:border-navy focus:ring-navy dark:focus:border-navy-tint dark:focus:ring-navy-tint rounded-lg p-3"
                            disabled={true}
                        />

                        <Input
                            type="password"
                            placeholder={t('signup.passwordPlaceholder')}
                            error={errors.password?.message}
                            {...register('password')}
                            className="bg-gray-50 dark:bg-gray-900 border-gray-200 dark:border-gray-800 text-gray-900 dark:text-white placeholder:text-gray-400 dark:placeholder:text-gray-500 focus:bg-white dark:focus:bg-gray-900 focus:border-navy focus:ring-navy dark:focus:border-navy-tint dark:focus:ring-navy-tint rounded-lg p-3"
                            disabled={true}
                        />

                        <Input
                            type="password"
                            placeholder={t('signup.confirmPasswordPlaceholder')}
                            error={errors.confirmPassword?.message}
                            {...register('confirmPassword')}
                            className="bg-gray-50 dark:bg-gray-900 border-gray-200 dark:border-gray-800 text-gray-900 dark:text-white placeholder:text-gray-400 dark:placeholder:text-gray-500 focus:bg-white dark:focus:bg-gray-900 focus:border-navy focus:ring-navy dark:focus:border-navy-tint dark:focus:ring-navy-tint rounded-lg p-3"
                            disabled={true}
                        />

                        <Button
                            type="submit"
                            className={`w-full py-3 font-semibold rounded-lg shadow-md transition-all mt-2 bg-gray-300 dark:bg-gray-800 text-gray-500 dark:text-gray-400 cursor-not-allowed shadow-none`}
                            isLoading={isLoading}
                            disabled={true}
                        >
                            {t('signup.registrationClosed')}
                        </Button>
                        <p className="text-xs text-center text-gray-500 dark:text-gray-400 mt-2">
                            {t('signup.inviteOnlyNotice')}
                        </p>
                    </form>

                    <div className="mt-8 text-center text-sm text-gray-500 dark:text-gray-400">
                        {t('signup.alreadyHaveAccount')}{' '}
                        <Link to="/login" className="text-navy dark:text-navy-tint font-semibold hover:underline">
                            {t('signup.signIn')}
                        </Link>
                    </div>
                </div>
            </div>

            {/* Right Side - Headline over brand background */}
            <div className="hidden lg:flex flex-1 relative items-center justify-end p-12 xl:p-24 bg-transparent">
                <div className="relative z-10 max-w-lg text-right">
                    <h2 className="text-5xl font-bold tracking-tight text-black dark:text-white leading-[1.1]">
                        {t('signup.heroTitle')}<br />
                        <span className="text-navy dark:text-navy-tint">
                            {t('signup.heroTitleAccent')}
                        </span>
                    </h2>
                    <p className="mt-6 text-lg text-black/72 dark:text-white/72 leading-relaxed max-w-md ml-auto">
                        {t('signup.heroDescription')}
                    </p>
                </div>
            </div>
        </div>
    );
};

