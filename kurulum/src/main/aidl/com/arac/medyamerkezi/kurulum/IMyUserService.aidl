package com.arac.medyamerkezi.kurulum;

interface IMyUserService {
    void setInstaller(String packageName, String installerPackageName);
    void execCommand(String uri);
    void destroy();
}
