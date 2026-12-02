cmake_minimum_required(VERSION 3.22.1)
project(dimm_ai_graphics LANGUAGES CXX)

find_program(GLSLANG_VALIDATOR glslangValidator REQUIRED)
find_program(SPIRV_VAL spirv-val REQUIRED)
find_package(Python3 COMPONENTS Interpreter REQUIRED)

set(SHADER_SOURCE ${CMAKE_CURRENT_SOURCE_DIR}/shaders/sharpen.comp)
set(SHADER_SPV ${CMAKE_CURRENT_BINARY_DIR}/sharpen.comp.spv)
set(SHADER_HEADER ${CMAKE_CURRENT_BINARY_DIR}/generated/sharpen_spv.h)

add_custom_command(
    OUTPUT ${SHADER_HEADER}
    COMMAND ${GLSLANG_VALIDATOR} --target-env vulkan1.0 -V ${SHADER_SOURCE} -o ${SHADER_SPV}
    COMMAND ${SPIRV_VAL} --target-env vulkan1.0 ${SHADER_SPV}
    COMMAND ${Python3_EXECUTABLE} ${CMAKE_CURRENT_SOURCE_DIR}/tools/embed_spirv.py ${SHADER_SPV} ${SHADER_HEADER}
    DEPENDS ${SHADER_SOURCE} ${CMAKE_CURRENT_SOURCE_DIR}/tools/embed_spirv.py
    VERBATIM
)
add_custom_target(dimm_shaders DEPENDS ${SHADER_HEADER})

add_library(dimm_graphics SHARED native_engine.cpp)
add_dependencies(dimm_graphics dimm_shaders)
target_include_directories(dimm_graphics PRIVATE ${CMAKE_CURRENT_BINARY_DIR}/generated)
target_compile_options(dimm_graphics PRIVATE -Wall -Wextra -Werror=return-type)

find_library(log-lib log)
find_library(vulkan-lib vulkan)
target_link_libraries(dimm_graphics ${log-lib} ${vulkan-lib})
