package com.playora.mausmap;

interface IMapper {
    void destroy() = 16777114;
    void setConfig(String json) = 1;
    void setEnabled(boolean on) = 2;
    boolean isEnabled() = 3;
    String status() = 4;
}
